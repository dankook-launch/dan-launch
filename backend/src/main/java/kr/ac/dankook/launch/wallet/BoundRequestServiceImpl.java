package kr.ac.dankook.launch.wallet;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;
import kr.ac.dankook.launch.common.error.*;
import kr.ac.dankook.launch.common.port.BoundRequestService;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

@Service
public class BoundRequestServiceImpl implements BoundRequestService {
  private final NamedParameterJdbcTemplate jdbc;
  private final ObjectMapper json;

  public BoundRequestServiceImpl(NamedParameterJdbcTemplate jdbc, ObjectMapper json) {
    this.jdbc = jdbc;
    this.json = json;
  }

  @Transactional(propagation = Propagation.REQUIRES_NEW)
  public void reserve(String key, long member, String hash) {
    jdbc.update(
        """
        INSERT INTO request_key(request_key,member_id,action,input_hash,status)
        VALUES (:key,:member,'REWARD_BULK',:hash,'PROCESSING') ON CONFLICT DO NOTHING
        """,
        Map.of("key", key, "member", member, "hash", hash));
    read(key, member, hash, false);
  }

  @Transactional(propagation = Propagation.MANDATORY)
  public State lock(String key, long member, String hash) {
    return read(key, member, hash, true);
  }

  private State read(String key, long member, String hash, boolean lock) {
    return jdbc.queryForObject(
        "SELECT member_id,action,input_hash,status,result_id,failure_json::text FROM request_key"
            + " WHERE request_key=:key"
            + (lock ? " FOR UPDATE" : ""),
        Map.of("key", key),
        (r, n) -> {
          if (r.getLong("member_id") != member || !"REWARD_BULK".equals(r.getString("action")))
            throw new BusinessException(CommonErrorCode.REQUEST_KEY_MISMATCH);
          if (!hash.equals(r.getString("input_hash")))
            throw new BusinessException(CommonErrorCode.REQUEST_BODY_CHANGED);
          String failure = r.getString("failure_json");
          return new State(
              r.getString("status"),
              r.getObject("result_id", Long.class),
              failure == null ? null : decode(failure));
        });
  }

  @Transactional(propagation = Propagation.MANDATORY)
  public void succeed(String key, long id) {
    changed(
        jdbc.update(
            "UPDATE request_key SET"
                + " status='SUCCEEDED',result_type='REWARD_BATCH',result_id=:id,updated_at=clock_timestamp()"
                + " WHERE request_key=:key AND action='REWARD_BULK' AND status='PROCESSING'",
            Map.of("key", key, "id", id)));
  }

  @Transactional(propagation = Propagation.MANDATORY)
  public void fail(String key, BusinessException failure) {
    try {
      String body =
          json.writeValueAsString(
              new Failure(
                  failure.code().name(),
                  failure.code().status().value(),
                  failure.code().message(),
                  failure.details()));
      changed(
          jdbc.update(
              "UPDATE request_key SET status='FAILED',result_type=:code,failure_json=CAST(:failure"
                  + " AS jsonb),updated_at=clock_timestamp() WHERE request_key=:key AND"
                  + " action='REWARD_BULK' AND status='PROCESSING'",
              Map.of("key", key, "code", failure.code().name(), "failure", body)));
    } catch (JsonProcessingException e) {
      throw new IllegalStateException("Cannot encode request failure", e);
    }
  }

  private static void changed(int count) {
    if (count != 1) throw new IllegalStateException("Request is not PROCESSING");
  }

  public record Failure(String code, int status, String message, Map<String, Object> details) {}

  private BusinessException decode(String body) {
    try {
      Failure f = json.readValue(body, Failure.class);
      return new BusinessException(
          new ErrorCode() {
            public String name() {
              return f.code();
            }

            public HttpStatus status() {
              return HttpStatus.valueOf(f.status());
            }

            public String message() {
              return f.message();
            }
          },
          f.details());
    } catch (JsonProcessingException e) {
      throw new IllegalStateException("Cannot decode request failure", e);
    }
  }
}
