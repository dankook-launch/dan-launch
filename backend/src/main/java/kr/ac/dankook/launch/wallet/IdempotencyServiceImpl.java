package kr.ac.dankook.launch.wallet;

import java.util.*;
import kr.ac.dankook.launch.common.code.RequestAction;
import kr.ac.dankook.launch.common.error.*;
import kr.ac.dankook.launch.common.port.IdempotencyService;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

@Service
public class IdempotencyServiceImpl implements IdempotencyService {
  private final NamedParameterJdbcTemplate jdbc;
  public IdempotencyServiceImpl(NamedParameterJdbcTemplate jdbc) { this.jdbc=jdbc; }
  @Transactional(propagation = Propagation.MANDATORY)
  public Optional<StoredResult> acquire(String key,long memberId,RequestAction action) {
    var p=Map.of("key",key,"member",memberId,"action",action.name());
    if(jdbc.update("INSERT INTO request_key(request_key,member_id,action,status) VALUES (:key,:member,:action,'PROCESSING') ON CONFLICT (request_key) DO NOTHING",p)==1) return Optional.empty();
    return Optional.of(jdbc.queryForObject("SELECT member_id,action,status,result_type,result_id FROM request_key WHERE request_key=:key",p,(rs,i)->{
      if(rs.getLong("member_id")!=memberId || !action.name().equals(rs.getString("action"))) throw new BusinessException(CommonErrorCode.REQUEST_KEY_MISMATCH);
      if("PROCESSING".equals(rs.getString("status"))) throw new BusinessException(CommonErrorCode.REQUEST_IN_PROGRESS);
      return new StoredResult(rs.getString("status"),rs.getString("result_type"),rs.getObject("result_id",Long.class));
    }));
  }
  @Transactional(propagation = Propagation.MANDATORY)
  public void succeed(String key,String resultType,long resultId) {
    if(jdbc.update("UPDATE request_key SET status='SUCCEEDED',result_type=:type,result_id=:id,updated_at=clock_timestamp() WHERE request_key=:key AND status='PROCESSING'",Map.of("key",key,"type",resultType,"id",resultId))!=1) throw new IllegalStateException("선점된 요청 키가 없습니다.");
  }
  @Transactional(propagation = Propagation.REQUIRES_NEW)
  public void recordFailure(String key,long memberId,RequestAction action,String errorCode) {
    jdbc.update("INSERT INTO request_key(request_key,member_id,action,status,result_type) VALUES (:key,:member,:action,'FAILED',LEFT(:code,20)) ON CONFLICT (request_key) DO NOTHING",Map.of("key",key,"member",memberId,"action",action.name(),"code",errorCode));
  }
}
