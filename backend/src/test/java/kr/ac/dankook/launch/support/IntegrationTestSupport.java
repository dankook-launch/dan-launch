package kr.ac.dankook.launch.support;

import static org.assertj.core.api.Assertions.assertThat;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.test.context.*;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
public abstract class IntegrationTestSupport {
  static final PostgreSQLContainer<?> POSTGRES=new PostgreSQLContainer<>("postgres:16");
  static { POSTGRES.start(); }
  @DynamicPropertySource static void datasource(DynamicPropertyRegistry r) {
    r.add("spring.datasource.url",POSTGRES::getJdbcUrl);
    r.add("spring.datasource.username",POSTGRES::getUsername);
    r.add("spring.datasource.password",POSTGRES::getPassword);
  }
  @Autowired protected NamedParameterJdbcTemplate jdbc;
  @Autowired protected TransactionTemplate tx;
  @Autowired protected MockMvc mvc;
  @Autowired protected ObjectMapper om;
  protected long count(String sql,Map<String,?> params) { return jdbc.queryForObject(sql,params,Long.class); }
  protected void assertIntegrity() throws Exception {
    String sql=new ClassPathResource("integrity.sql").getContentAsString(StandardCharsets.UTF_8);
    for(String statement:sql.split(";")) if(!statement.isBlank()) assertThat(jdbc.queryForList(statement,Map.of())).isEmpty();
  }
}
