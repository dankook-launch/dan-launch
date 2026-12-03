package kr.ac.dankook.launch.pledge;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.IntFunction;
import kr.ac.dankook.launch.common.error.BusinessException;
import kr.ac.dankook.launch.common.port.LedgerService;
import kr.ac.dankook.launch.common.port.PaymentService;
import kr.ac.dankook.launch.common.port.WalletService;
import kr.ac.dankook.launch.pledge.CancelTxService.CancelCommand;
import kr.ac.dankook.launch.pledge.PledgeTxService.PledgeCommand;
import kr.ac.dankook.launch.pledge.PledgeViews.PledgeResult;
import kr.ac.dankook.launch.pledge.support.PledgeFixtures;
import kr.ac.dankook.launch.pledge.support.PledgeFixtures.BenefitSpec;
import kr.ac.dankook.launch.pledge.support.PledgeTestPorts;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/** B.6 테스트 목록. 실제 PostgreSQL 16 (Testcontainers). 테스트마다 새 회원·팀·프로젝트를 만든다. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Testcontainers
@Import(PledgeTestPorts.class)
class PledgeIntegrationTest {
  @Container @ServiceConnection
  static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16");

  @Autowired MockMvc mvc;
  @Autowired NamedParameterJdbcTemplate jdbc;
  @Autowired TransactionTemplate tx;
  @Autowired WalletService wallets;
  @Autowired PaymentService payments;
  @Autowired LedgerService ledger;
  @Autowired PledgeFacade pledgeFacade;
  @Autowired CancelFacade cancelFacade;

  PledgeFixtures fx;

  /** 요구사항 3.1.1 혜택 구성: 3,000 무제한 / 10,000 무제한 / 20,000 정원 10 */
  static final List<BenefitSpec> STANDARD =
      List.of(
          new BenefitSpec(3000, "혜택 1", null),
          new BenefitSpec(10000, "혜택 2", null),
          new BenefitSpec(20000, "혜택 3", 10));

  @BeforeEach
  void setUp() {
    fx = new PledgeFixtures(jdbc, tx, wallets, payments, ledger);
  }

  // ------------------------------------------------------------ helpers

  long ongoing(String policy, List<BenefitSpec> benefits) {
    long leader = fx.member();
    return fx.ongoingProject(
        fx.team(leader), 150_000, policy, OffsetDateTime.now().plusDays(7), benefits);
  }

  PledgeResult pledge(long member, long project, long amount, List<Long> expected) {
    return pledgeFacade.pledge(new PledgeCommand(member, project, amount, expected, key()));
  }

  static String key() {
    return UUID.randomUUID().toString();
  }

  long count(String sql, Map<String, ?> params) {
    return jdbc.queryForObject(sql, params, Long.class);
  }

  Integer remaining(long project, long min) {
    return jdbc.queryForObject(
        "SELECT remaining FROM benefit WHERE project_id = :p AND min_amount = :m",
        Map.of("p", project, "m", min),
        Integer.class);
  }

  void assertIntegrity() throws Exception {
    String checks =
        new ClassPathResource("integrity.sql").getContentAsString(StandardCharsets.UTF_8);
    for (String sql : checks.split(";"))
      if (!sql.isBlank())
        assertThat(jdbc.getJdbcTemplate().queryForList(sql)).as(sql.trim().lines().findFirst().orElse("")).isEmpty();
  }

  record Result<T>(T value, Throwable error) {
    boolean ok() {
      return error == null;
    }
  }

  /** 공통 11.1 Concurrency.run 과 같은 동작 (C 의 support 가 머지되면 그것으로 교체). */
  static <T> List<Result<T>> run(int threads, IntFunction<Callable<T>> taskOf)
      throws InterruptedException {
    ExecutorService pool = Executors.newFixedThreadPool(threads);
    CountDownLatch ready = new CountDownLatch(threads), start = new CountDownLatch(1);
    List<Future<T>> futures = new ArrayList<>();
    for (int i = 0; i < threads; i++) {
      Callable<T> task = taskOf.apply(i);
      futures.add(
          pool.submit(
              () -> {
                ready.countDown();
                start.await();
                return task.call();
              }));
    }
    ready.await();
    start.countDown();
    List<Result<T>> results = new ArrayList<>();
    for (Future<T> f : futures) {
      try {
        results.add(new Result<>(f.get(60, TimeUnit.SECONDS), null));
      } catch (ExecutionException e) {
        results.add(new Result<>(null, e.getCause()));
      } catch (Exception e) {
        results.add(new Result<>(null, e));
      }
    }
    pool.shutdownNow();
    return results;
  }

  static String code(Throwable t) {
    return t instanceof BusinessException b ? b.code().name() : String.valueOf(t);
  }

  // ------------------------------------------------------------ TS

  @Test
  void TS01_누적형_25000_혜택123() throws Exception {
    long p = ongoing("CUMULATIVE", STANDARD);
    long m = fx.memberWithBalance(30_000);

    PledgeResult r = pledge(m, p, 25_000, List.of(3000L, 10000L, 20000L));

    assertThat(r.grantedBenefits()).extracting(PledgeViews.GrantedBenefit::minAmount)
        .containsExactly(3000L, 10000L, 20000L);
    assertThat(r.balanceAfter()).isEqualTo(5_000);
    assertThat(remaining(p, 20000)).isEqualTo(9);
    assertThat(fx.balance(m)).isEqualTo(5_000);
    assertThat(fx.projectBalance(p)).isEqualTo(25_000);
    var id = Map.of("id", r.pledgeId());
    assertThat(count("SELECT count(*) FROM pledge WHERE pledge_id = :id AND status = 'PAID'", id)).isEqualTo(1);
    assertThat(count("SELECT count(*) FROM pledge_benefit WHERE pledge_id = :id AND status = 'GRANTED'", id)).isEqualTo(3);
    assertThat(count("SELECT count(*) FROM payment WHERE pledge_id = :id", id)).isEqualTo(1);
    assertThat(count("""
        SELECT count(*) FROM transfer t JOIN payment pay ON pay.payment_id = t.payment_id
         WHERE pay.pledge_id = :id AND t.type = 'PLEDGE'""", id)).isEqualTo(1);
    assertIntegrity();
  }

  @Test
  void TS01b_택1형_25000_혜택3만() throws Exception {
    long p = ongoing("SINGLE", STANDARD);
    long m = fx.memberWithBalance(30_000);

    PledgeResult r = pledge(m, p, 25_000, List.of(20000L));

    assertThat(count("SELECT count(*) FROM pledge_benefit WHERE pledge_id = :id", Map.of("id", r.pledgeId())))
        .isEqualTo(1);
    assertThat(r.grantedBenefits()).extracting(PledgeViews.GrantedBenefit::minAmount).containsExactly(20000L);
    assertThat(remaining(p, 20000)).isEqualTo(9);
    assertIntegrity();
  }

  @Test
  void TS02_잔액부족_실패() throws Exception {
    long p = ongoing("CUMULATIVE", STANDARD);
    long m = fx.memberWithBalance(10_000);

    assertThatThrownBy(() -> pledge(m, p, 25_000, List.of(3000L, 10000L, 20000L)))
        .isInstanceOfSatisfying(
            BusinessException.class,
            e -> {
              assertThat(e.code().name()).isEqualTo("INSUFFICIENT_BALANCE");
              assertThat(e.details()).containsEntry("balance", 10_000L);
            });

    assertThat(count("SELECT count(*) FROM pledge WHERE member_id = :m", Map.of("m", m))).isZero();
    assertThat(remaining(p, 20000)).isEqualTo(10);
    assertThat(fx.balance(m)).isEqualTo(10_000);
    assertIntegrity();
  }

  @Test
  void TS03_마지막한자리_동시2건_1건만() throws Exception {
    long p = ongoing("CUMULATIVE", List.of(new BenefitSpec(5000, "한정", 1)));
    long a = fx.memberWithBalance(10_000), b = fx.memberWithBalance(10_000);
    long[] members = {a, b};

    var results = run(2, i -> () -> pledge(members[i], p, 5_000, List.of(5000L)));

    assertThat(results.stream().filter(Result::ok)).hasSize(1);
    var failed = results.stream().filter(r -> !r.ok()).toList();
    assertThat(failed).hasSize(1);
    assertThat(code(failed.get(0).error())).isEqualTo("BENEFIT_CHANGED");
    assertThat(remaining(p, 5000)).isZero();
    assertThat(fx.balance(a) + fx.balance(b)).isEqualTo(15_000); // 실패자는 그대로
    assertIntegrity();
  }

  @Test
  void TS03_부하_정원10_동시50건() throws Exception {
    long p = ongoing("CUMULATIVE", List.of(new BenefitSpec(5000, "한정", 10)));
    long[] members = new long[50];
    for (int i = 0; i < members.length; i++) members[i] = fx.memberWithBalance(5_000);

    long started = System.nanoTime();
    var results = run(50, i -> () -> pledge(members[i], p, 5_000, List.of(5000L)));
    long ms = (System.nanoTime() - started) / 1_000_000;

    long ok = results.stream().filter(Result::ok).count();
    assertThat(ok).isEqualTo(10);
    results.stream().filter(r -> !r.ok()).forEach(r ->
        assertThat(code(r.error())).isIn("BENEFIT_CHANGED", "BUSY",
            "org.springframework.dao.CannotAcquireLockException"));
    assertThat(remaining(p, 5000)).isZero();
    System.out.printf("[TS03 부하] 50건 동시, 성공 %d, 소요 %d ms%n", ok, ms);
    assertIntegrity();
  }

  @Test
  void TS04_종료시각_직후_거부() throws Exception {
    long p = ongoing("CUMULATIVE", STANDARD);
    long m = fx.memberWithBalance(10_000);
    jdbc.update("UPDATE project SET end_at = clock_timestamp() - INTERVAL '1 second' WHERE project_id = :p",
        Map.of("p", p));

    assertThatThrownBy(() -> pledge(m, p, 5_000, List.of(3000L)))
        .isInstanceOfSatisfying(BusinessException.class,
            e -> assertThat(e.code().name()).isEqualTo("PROJECT_NOT_OPEN"));
    assertThat(fx.balance(m)).isEqualTo(10_000);
  }

  @Test
  void TS04_마감처리중_거부() throws Exception {
    long p = ongoing("CUMULATIVE", STANDARD);
    long m = fx.memberWithBalance(10_000);
    CountDownLatch locked = new CountDownLatch(1);

    // 마감(D) 흉내: project FOR UPDATE → FAILED 로 바꾸고 1초 뒤 커밋
    Thread closer = new Thread(() -> tx.executeWithoutResult(s -> {
      jdbc.queryForList("SELECT project_id FROM project WHERE project_id = :p FOR UPDATE",
          Map.of("p", p), Long.class);
      jdbc.update("""
          UPDATE project SET status = 'FAILED', confirmed_amount = 0, judged_at = clock_timestamp(),
                 end_at = clock_timestamp() WHERE project_id = :p""", Map.of("p", p));
      locked.countDown();
      try { Thread.sleep(1000); } catch (InterruptedException ignored) { }
    }));
    closer.start();
    locked.await();

    assertThatThrownBy(() -> pledge(m, p, 5_000, List.of(3000L)))
        .isInstanceOfSatisfying(BusinessException.class,
            e -> assertThat(e.code().name()).isEqualTo("PROJECT_NOT_OPEN"));
    closer.join();
    assertThat(fx.balance(m)).isEqualTo(10_000);
  }

  @Test
  void TS05_같은키_동시2회_1건() throws Exception {
    long p = ongoing("CUMULATIVE", STANDARD);
    long m = fx.memberWithBalance(30_000);
    String k = key();

    var results = run(2, i -> () -> pledgeFacade.pledge(
        new PledgeCommand(m, p, 10_000, List.of(3000L, 10000L), k)));

    assertThat(results).allMatch(Result::ok);
    assertThat(results.get(0).value().pledgeId()).isEqualTo(results.get(1).value().pledgeId());
    assertThat(results.stream().filter(r -> r.value().replay())).hasSize(1);
    assertThat(count("SELECT count(*) FROM pledge WHERE member_id = :m", Map.of("m", m))).isEqualTo(1);
    assertThat(fx.balance(m)).isEqualTo(20_000);
    assertIntegrity();
  }

  @Test
  void TS05_같은키_순차재전송() throws Exception {
    long p = ongoing("CUMULATIVE", STANDARD);
    long m = fx.memberWithBalance(30_000);
    var login = fx.login(m);
    String k = key();
    String body = "{\"amount\":10000,\"expectedMinAmounts\":[3000,10000]}";

    mvc.perform(post("/api/projects/{p}/pledges", p).with(user(login)).with(csrf())
            .header("Idempotency-Key", k).contentType("application/json").content(body))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.replay").value(false))
        .andExpect(jsonPath("$.deducted").value(10000));
    mvc.perform(post("/api/projects/{p}/pledges", p).with(user(login)).with(csrf())
            .header("Idempotency-Key", k).contentType("application/json").content(body))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.replay").value(true));

    assertThat(count("SELECT count(*) FROM pledge WHERE member_id = :m", Map.of("m", m))).isEqualTo(1);
    assertThat(fx.balance(m)).isEqualTo(20_000);
  }

  @Test
  void TS06_진행중_취소() throws Exception {
    long p = ongoing("CUMULATIVE", STANDARD);
    long m = fx.memberWithBalance(30_000);
    PledgeResult r = pledge(m, p, 25_000, List.of(3000L, 10000L, 20000L));

    var login = fx.login(m);
    mvc.perform(post("/api/me/pledges/{id}/cancel", r.pledgeId()).with(user(login)).with(csrf())
            .header("Idempotency-Key", key()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.refundedAmount").value(25000))
        .andExpect(jsonPath("$.replay").value(false));

    var id = Map.of("id", r.pledgeId());
    assertThat(count("""
        SELECT count(*) FROM refund rf JOIN payment pay ON pay.payment_id = rf.payment_id
         WHERE pay.pledge_id = :id AND rf.reason = 'CANCEL' AND rf.status = 'DONE'""", id)).isEqualTo(1);
    assertThat(fx.balance(m)).isEqualTo(30_000);
    assertThat(fx.projectBalance(p)).isZero();
    assertThat(remaining(p, 20000)).isEqualTo(10);
    assertThat(count("SELECT count(*) FROM pledge WHERE pledge_id = :id AND status = 'CANCELED'", id)).isEqualTo(1);
    assertThat(count("SELECT count(*) FROM pledge_benefit WHERE pledge_id = :id AND status = 'CANCELED'", id)).isEqualTo(3);
    assertIntegrity();
  }

  // ------------------------------------------------------------ B-07, B-08

  @Test
  void B07_이중취소_409_남의후원_404_마감후_409() throws Exception {
    long p = ongoing("CUMULATIVE", STANDARD);
    long m = fx.memberWithBalance(30_000), other = fx.member();
    PledgeResult r1 = pledge(m, p, 5_000, List.of(3000L));
    PledgeResult r2 = pledge(m, p, 5_000, List.of(3000L));

    cancelFacade.cancel(new CancelCommand(m, r1.pledgeId(), key()));
    mvc.perform(post("/api/me/pledges/{id}/cancel", r1.pledgeId()).with(user(fx.login(m))).with(csrf())
            .header("Idempotency-Key", key()))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("PLEDGE_NOT_CANCELABLE"));
    mvc.perform(post("/api/me/pledges/{id}/cancel", r2.pledgeId()).with(user(fx.login(other))).with(csrf())
            .header("Idempotency-Key", key()))
        .andExpect(status().isNotFound());

    jdbc.update("UPDATE project SET end_at = clock_timestamp() - INTERVAL '1 second' WHERE project_id = :p",
        Map.of("p", p));
    mvc.perform(post("/api/me/pledges/{id}/cancel", r2.pledgeId()).with(user(fx.login(m))).with(csrf())
            .header("Idempotency-Key", key()))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("PLEDGE_NOT_CANCELABLE"));
    assertIntegrity();
  }

  @Test
  void B08_본인후원만() throws Exception {
    long p = ongoing("CUMULATIVE", STANDARD);
    long m = fx.memberWithBalance(30_000), other = fx.memberWithBalance(30_000);
    PledgeResult mine = pledge(m, p, 25_000, List.of(3000L, 10000L, 20000L));
    pledge(other, p, 5_000, List.of(3000L));

    mvc.perform(get("/api/me/pledges").with(user(fx.login(m))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(1))
        .andExpect(jsonPath("$[0].pledgeId").value(mine.pledgeId()))
        .andExpect(jsonPath("$[0].cancelable").value(true))
        .andExpect(jsonPath("$[0].refund").doesNotExist())
        .andExpect(jsonPath("$[0].benefits.length()").value(3))
        .andExpect(jsonPath("$[0].benefits[0].grantStatus").value("GRANTED"));
    mvc.perform(get("/api/pledges/{id}", mine.pledgeId()).with(user(fx.login(other))))
        .andExpect(status().isNotFound());
  }

  // ------------------------------------------------------------ B-01

  @Test
  void B01_DRAFT만_수정_중복최소금액_400() throws Exception {
    long leader = fx.member();
    long team = fx.team(leader);
    long draft = fx.draftProject(team, "CUMULATIVE", List.of());
    var login = fx.login(leader);
    String body = """
        {"benefits":[{"minAmount":3000,"name":"스티커","description":"감사 스티커","capacity":null},
                     {"minAmount":20000,"name":"한정판","description":"선착순","capacity":10}]}""";

    mvc.perform(put("/api/manage/projects/{p}/benefits", draft).with(user(login)).with(csrf())
            .contentType("application/json").content(body))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.editable").value(true))
        .andExpect(jsonPath("$.benefits.length()").value(2))
        .andExpect(jsonPath("$.benefits[1].remaining").value(10));

    String dup = """
        {"benefits":[{"minAmount":3000,"name":"a","description":"a"},{"minAmount":3000,"name":"b","description":"b"}]}""";
    mvc.perform(put("/api/manage/projects/{p}/benefits", draft).with(user(login)).with(csrf())
            .contentType("application/json").content(dup))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    mvc.perform(put("/api/manage/projects/{p}/benefits", draft).with(user(login)).with(csrf())
            .contentType("application/json").content("{\"benefits\":[{\"minAmount\":500,\"name\":\"a\",\"description\":\"a\"}]}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.fieldErrors['benefits[0].minAmount']").exists());

    // 팀원이 아니면 403
    mvc.perform(put("/api/manage/projects/{p}/benefits", draft).with(user(fx.login(fx.member()))).with(csrf())
            .contentType("application/json").content(body))
        .andExpect(status().isForbidden());

    // IN_REVIEW 에서는 409, 데이터 불변
    jdbc.update("UPDATE project SET status = 'IN_REVIEW' WHERE project_id = :p", Map.of("p", draft));
    mvc.perform(put("/api/manage/projects/{p}/benefits", draft).with(user(login)).with(csrf())
            .contentType("application/json").content("{\"benefits\":[]}"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("INVALID_STATE"));
    assertThat(count("SELECT count(*) FROM benefit WHERE project_id = :p", Map.of("p", draft))).isEqualTo(2);
    mvc.perform(get("/api/manage/projects/{p}/benefits", draft).with(user(login)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.editable").value(false));
  }

  // ------------------------------------------------------------ B-02, B-09, API

  @Test
  void B09_진행중만_마감임박순_B02_비공개상태_404() throws Exception {
    long leader = fx.member();
    long team = fx.team(leader);
    OffsetDateTime now = OffsetDateTime.now();
    long later = fx.ongoingProject(team, 100_000, "CUMULATIVE", now.plusDays(9), STANDARD);
    long sooner = fx.ongoingProject(team, 100_000, "CUMULATIVE", now.plusDays(1), STANDARD);
    long draft = fx.draftProject(team, "CUMULATIVE", STANDARD);

    String json = mvc.perform(get("/api/projects").param("size", "100"))
        .andExpect(status().isOk())
        .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    List<Integer> ids = com.jayway.jsonpath.JsonPath.read(json, "$.content[*].projectId");
    assertThat(ids).contains((int) sooner, (int) later).doesNotContain((int) draft);
    assertThat(ids.indexOf((int) sooner)).isLessThan(ids.indexOf((int) later));

    mvc.perform(get("/api/projects").param("category", "NOPE")).andExpect(status().isBadRequest());

    mvc.perform(get("/api/projects/{p}", sooner))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.canPledge").value(true))
        .andExpect(jsonPath("$.isTeamMember").value(false))
        .andExpect(jsonPath("$.benefits[0].maxAmount").value(9999))
        .andExpect(jsonPath("$.benefits[2].maxAmount").doesNotExist());
    mvc.perform(get("/api/projects/{p}", draft)).andExpect(status().isNotFound());
    mvc.perform(get("/api/projects/{p}", draft).with(user(fx.login(leader))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.isTeamMember").value(true));
  }

  @Test
  void 미리보기와_API_오류() throws Exception {
    long p = ongoing("CUMULATIVE", STANDARD);
    long m = fx.memberWithBalance(10_000);
    var login = fx.login(m);

    mvc.perform(get("/api/projects/{p}/benefit-preview", p).param("amount", "15000"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.cheerOnly").value(false))
        .andExpect(jsonPath("$.targetMinAmounts.length()").value(2))
        .andExpect(jsonPath("$.benefits[2].eligible").value(false));
    mvc.perform(get("/api/projects/{p}/benefit-preview", p).param("amount", "2000"))
        .andExpect(jsonPath("$.cheerOnly").value(true));
    mvc.perform(get("/api/projects/{p}/pledge-preview", p).param("amount", "25000"))
        .andExpect(status().isUnauthorized());
    mvc.perform(get("/api/projects/{p}/pledge-preview", p).param("amount", "25000").with(user(login)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.balance").value(10000))
        .andExpect(jsonPath("$.expectedBalance").value(-15000))
        .andExpect(jsonPath("$.insufficient").value(true))
        .andExpect(jsonPath("$.open").value(true));
    mvc.perform(get("/api/projects/{p}/pledge-preview", p).param("amount", "500").with(user(login)))
        .andExpect(status().isBadRequest());

    String body = "{\"amount\":5000,\"expectedMinAmounts\":[3000]}";
    mvc.perform(post("/api/projects/{p}/pledges", p).with(user(login)).with(csrf())
            .contentType("application/json").content(body))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_INPUT")); // Idempotency-Key 누락
    mvc.perform(post("/api/projects/{p}/pledges", p).with(user(login)).with(csrf())
            .header("Idempotency-Key", key()).contentType("application/json")
            .content("{\"amount\":5000,\"expectedMinAmounts\":[]}"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("BENEFIT_CHANGED"))
        .andExpect(jsonPath("$.details.preview.targetMinAmounts[0]").value(3000));
    mvc.perform(post("/api/projects/{p}/pledges", 999_999_999L).with(user(login)).with(csrf())
            .header("Idempotency-Key", key()).contentType("application/json").content(body))
        .andExpect(status().isNotFound());
    assertThat(fx.balance(m)).isEqualTo(10_000);
  }
}
