package kr.ac.dankook.launch.wallet;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import java.util.List;
import kr.ac.dankook.launch.common.code.*;
import kr.ac.dankook.launch.common.error.BusinessException;
import kr.ac.dankook.launch.common.port.*;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

class PortValidationTest {
  @Test void invalidPaymentTargetsAreRejectedBeforeWriting() {
    var jdbc=mock(NamedParameterJdbcTemplate.class);
    var payments=new PaymentServiceImpl(jdbc);
    assertThatThrownBy(()->payments.create(1,PaymentType.CHARGE,999,null,null)).isInstanceOf(BusinessException.class);
    assertThatThrownBy(()->payments.create(1,PaymentType.REG_FEE,9999,1L,null)).isInstanceOf(BusinessException.class);
    assertThatThrownBy(()->payments.create(1,PaymentType.PLEDGE,1000,1L,2L)).isInstanceOf(BusinessException.class);
    verifyNoInteractions(jdbc);
  }
  @Test void allCommandsAreValidatedBeforeAnyWalletIsLocked() {
    var jdbc=mock(NamedParameterJdbcTemplate.class);
    var ledger=new LedgerServiceImpl(jdbc);
    assertThatThrownBy(()->ledger.moveAll(List.of(
      new TransferCommand(TransferType.CHARGE,null,1,1000,TransferCause.payment(1)),
      new TransferCommand(TransferType.REFUND,1L,2,1000,TransferCause.payment(1)))))
      .isInstanceOf(BusinessException.class);
    assertThatThrownBy(()->ledger.move(TransferType.PLEDGE,1L,1,1000,TransferCause.payment(1))).isInstanceOf(BusinessException.class);
    verifyNoInteractions(jdbc);
  }
}
