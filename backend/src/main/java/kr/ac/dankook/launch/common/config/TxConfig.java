package kr.ac.dankook.launch.common.config;

import org.springframework.context.annotation.*;
import org.springframework.transaction.*;
import org.springframework.transaction.support.TransactionTemplate;

@Configuration
public class TxConfig {
  @Bean
  @Primary
  TransactionTemplate transactionTemplate(PlatformTransactionManager tm) {
    return new TransactionTemplate(tm);
  }

  @Bean("requiresNewTx") // 실패 기록 등 '별도 트랜잭션'용 (7.6)
  TransactionTemplate requiresNewTx(PlatformTransactionManager tm) {
    TransactionTemplate t = new TransactionTemplate(tm);
    t.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    return t;
  }
}
