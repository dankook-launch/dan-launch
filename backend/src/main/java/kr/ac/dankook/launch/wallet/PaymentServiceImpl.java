package kr.ac.dankook.launch.wallet;

import kr.ac.dankook.launch.common.code.PaymentType;
import kr.ac.dankook.launch.common.error.*;
import kr.ac.dankook.launch.common.port.PaymentService;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.namedparam.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

@Service
public class PaymentServiceImpl implements PaymentService {
  private final NamedParameterJdbcTemplate jdbc;
  public PaymentServiceImpl(NamedParameterJdbcTemplate jdbc) { this.jdbc=jdbc; }
  @Transactional(propagation = Propagation.MANDATORY)
  public long create(long memberId, PaymentType type, long amount, Long projectId, Long pledgeId) {
    if (type == PaymentType.CHARGE && (amount<1000 || amount>500000)) throw new BusinessException(WalletErrorCode.CHARGE_OUT_OF_RANGE);
    boolean valid = type != null && amount>0 && switch(type) {
      case CHARGE -> projectId==null && pledgeId==null;
      case PLEDGE -> projectId==null && pledgeId!=null;
      case REG_FEE -> projectId!=null && pledgeId==null && amount==10000;
    };
    if (!valid) throw new BusinessException(CommonErrorCode.INVALID_INPUT);
    var p=new MapSqlParameterSource().addValue("member",memberId).addValue("type",type.name()).addValue("amount",amount).addValue("project",projectId).addValue("pledge",pledgeId);
    try {
      return jdbc.queryForObject("INSERT INTO payment(member_id,type,amount,project_id,pledge_id,paid_at) VALUES (:member,:type,:amount,:project,:pledge,clock_timestamp()) RETURNING payment_id",p,Long.class);
    } catch (DataAccessException e) {
      if (Constraints.violated(e,"ux_payment_reg_fee")) throw new BusinessException(CommonErrorCode.INVALID_STATE);
      throw e;
    }
  }
}
