package kr.ac.dankook.launch.settle.reward;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.util.*;
import kr.ac.dankook.launch.common.error.*;
import kr.ac.dankook.launch.common.port.TeamAuthorization;
import kr.ac.dankook.launch.common.security.LoginMember;
import kr.ac.dankook.launch.settle.SettleErrorCode;
import kr.ac.dankook.launch.settle.closing.ClosingService;
import kr.ac.dankook.launch.settle.support.FinancialIntegrationSupport;
import kr.ac.dankook.launch.support.Concurrency;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.http.MediaType;

@Import(RewardDeliveryIntegrationTest.TeamConfig.class)
class RewardDeliveryIntegrationTest extends FinancialIntegrationSupport {
    @Autowired RewardDeliveryService service;
    @Autowired ClosingService closing;

    @TestConfiguration
    static class TeamConfig {
        /** A's contract only. Never registered outside this test context. */
        @Bean TeamAuthorization rewardTestAuthorization(NamedParameterJdbcTemplate jdbc) {
            return new TeamAuthorization() {
                public long requireProjectMember(long member,long project) {
                    var teams=jdbc.queryForList("SELECT team_id FROM project WHERE project_id=:id",Map.of("id",project),Long.class);
                    if (teams.isEmpty()) throw new BusinessException(CommonErrorCode.NOT_FOUND);
                    if (roleInProject(member,project).isEmpty()) throw new BusinessException(CommonErrorCode.FORBIDDEN);
                    return teams.getFirst();
                }
                public Optional<String> roleInProject(long member,long project) {
                    return jdbc.queryForList("""
                            SELECT tm.role FROM team_member tm JOIN project p USING(team_id)
                            WHERE p.project_id=:project AND tm.member_id=:member AND tm.status='ACTIVE'
                            """,Map.of("project",project,"member",member),String.class).stream().findFirst();
                }
                public long currentLeaderOf(long team) { throw new UnsupportedOperationException(); }
                public void requireActiveMember(long m,long t) { throw new UnsupportedOperationException(); }
                public void requireLeader(long m,long t) { throw new UnsupportedOperationException(); }
                public long requireProjectLeader(long m,long p) { throw new UnsupportedOperationException(); }
                public boolean isActiveMember(long m,long t) { throw new UnsupportedOperationException(); }
            };
        }
    }
    record Fixture(long actor,long supporter,long project,long pledge) {}
    Fixture fixture(boolean failMail,boolean close) {
        long actor=member(0),supporter=member(10000),project=project(1000,true);
        if (failMail) jdbc.update("UPDATE member SET email=:email WHERE member_id=:id",
                Map.of("email",key()+"+fail@test.local","id",supporter));
        jdbc.update("""
                INSERT INTO team_member(team_id,member_id,role,status)
                SELECT team_id,:member,'MEMBER','ACTIVE' FROM project WHERE project_id=:id
                """,Map.of("member",actor,"id",project));
        long pledge=pledge(supporter,project,2000,true).pledgeId();
        if (close) { expire(project);closing.closeDueProjects(); }
        return new Fixture(actor,supporter,project,pledge);
    }
    RewardDeliveryViews.Create email(Fixture f,String code) {
        return new RewardDeliveryViews.Create(f.pledge(),1000,RewardDeliveryViews.Method.EMAIL,code,"memo");
    }
    RewardDeliveryViews.Row create(Fixture f) { return service.create(f.actor(),f.project(),email(f,"CODE-1")); }
    LoginMember login(long id,String role) { return new LoginMember(id,"test@test.local","테스트",role,"x"); }
    long deliveries(Fixture f) { return count("SELECT count(*) FROM delivery WHERE project_id=:id",Map.of("id",f.project())); }
    long logs(long id) { return count("SELECT count(*) FROM email_log WHERE delivery_id=:id",Map.of("id",id)); }
    void error(Runnable action,kr.ac.dankook.launch.common.error.ErrorCode code) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(BusinessException.class,e -> assertThat(e.code()).isEqualTo(code));
    }

    record BulkFixture(Fixture f,List<Long> ids) {}
    BulkFixture bulkFixture(boolean close) {
        var f=fixture(true,false);
        var ids=List.of(f.pledge(),pledge(f.supporter(),f.project(),2000,true).pledgeId(),
                pledge(f.supporter(),f.project(),2000,true).pledgeId());
        if (close) { expire(f.project());closing.closeDueProjects(); }
        return new BulkFixture(f,ids);
    }
    RewardDeliveryViews.BulkDirectResult bulk(BulkFixture b,List<Long> ids) {
        return service.bulkDirect(b.f().actor(),b.f().project(),new RewardDeliveryViews.BulkDirect(1000,ids));
    }

    @Test void bulkDirectSkipsExistingEmailAndDirectAndReplaysWithoutChangingThem() {
        var b=bulkFixture(true);var f=b.f();var failed=create(f);
        var direct=service.create(f.actor(),f.project(),new RewardDeliveryViews.Create(b.ids().get(1),1000,RewardDeliveryViews.Method.DIRECT,null,"external"));
        assertThat(bulk(b,b.ids())).isEqualTo(new RewardDeliveryViews.BulkDirectResult(1,2));
        assertThat(bulk(b,b.ids())).isEqualTo(new RewardDeliveryViews.BulkDirectResult(0,3));
        assertThat(deliveries(f)).isEqualTo(3);assertThat(logs(failed.deliveryId())).isEqualTo(1);
        assertThat(jdbc.queryForMap("SELECT status,code_url,delivered_at FROM delivery WHERE delivery_id=:id",Map.of("id",failed.deliveryId())))
                .containsEntry("status","FAILED").containsEntry("code_url","CODE-1");
        assertThat(jdbc.queryForObject("SELECT memo FROM delivery WHERE delivery_id=:id",Map.of("id",direct.deliveryId()),String.class)).isEqualTo("external");
        assertThat(count("SELECT count(*) FROM email_log e JOIN delivery d USING(delivery_id) WHERE d.project_id=:id",Map.of("id",f.project()))).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT status FROM settlement WHERE project_id=:id",Map.of("id",f.project()),String.class)).isEqualTo("PENDING");
    }

    @Test void concurrentBulkDirectWithOppositeOrderHasNoDuplicateOrDeadlock() throws Exception {
        var b=bulkFixture(true);var reversed=b.ids().reversed();
        var results=Concurrency.run(2,i -> () -> bulk(b,i==0 ? b.ids() : reversed));
        assertThat(results).allMatch(Concurrency.Result::ok);
        assertThat(results.stream().mapToInt(r -> r.value().done()).sum()).isEqualTo(3);
        assertThat(results.stream().mapToInt(r -> r.value().skipped()).sum()).isEqualTo(3);
        assertThat(deliveries(b.f())).isEqualTo(3);
    }

    @Test void bulkDirectRacingIndividualEmailPreservesExactlyOneResultPerBenefit() throws Exception {
        var b=bulkFixture(true);
        var results=Concurrency.<Object>run(2,i -> i==0 ? () -> bulk(b,b.ids()) : () -> create(b.f()));
        assertThat(results.getFirst().ok()).isTrue();
        if (!results.get(1).ok()) assertThat(results.get(1).error())
                .isInstanceOfSatisfying(BusinessException.class,e -> assertThat(e.code()).isEqualTo(SettleErrorCode.ALREADY_DELIVERED));
        var result=(RewardDeliveryViews.BulkDirectResult)results.getFirst().value();
        assertThat(result.done()+result.skipped()).isEqualTo(3);
        assertThat(deliveries(b.f())).isEqualTo(3);
        assertThat(count("SELECT count(*) FROM email_log e JOIN delivery d USING(delivery_id) WHERE d.project_id=:id",Map.of("id",b.f().project())))
                .isEqualTo(results.get(1).ok() ? 1 : 0);
    }

    @Test void invalidBulkTargetRollsBackWholeSelectionAndCanceledTargetsAreRejected() {
        var b=bulkFixture(true);var other=fixture(false,true);
        error(() -> bulk(b,List.of(b.ids().getFirst(),other.pledge())),CommonErrorCode.NOT_FOUND);
        error(() -> service.bulkDirect(b.f().actor(),b.f().project(),new RewardDeliveryViews.BulkDirect(9999,b.ids())),CommonErrorCode.NOT_FOUND);
        assertThat(deliveries(b.f())).isZero();
        var ongoing=bulkFixture(false);
        error(() -> bulk(ongoing,ongoing.ids()),SettleErrorCode.REWARD_NOT_ALLOWED);
        cancelFacade.cancel(new kr.ac.dankook.launch.pledge.CancelTxService.CancelCommand(ongoing.f().supporter(),ongoing.f().pledge(),key()));
        expire(ongoing.f().project());closing.closeDueProjects();
        error(() -> bulk(ongoing,ongoing.ids()),SettleErrorCode.REWARD_NOT_ALLOWED);
        assertThat(deliveries(ongoing.f())).isZero();
    }

    @Test void secondBulkInsertFailureRollsBackEarlierInsertAndRetryCreatesAll() {
        var b=bulkFixture(true);
        jdbc.getJdbcTemplate().execute("CREATE FUNCTION d_bulk_test_fail() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN IF NEW.pledge_id="
                +b.ids().get(1)+" THEN RAISE EXCEPTION 'test second delivery failure'; END IF; RETURN NEW; END $$");
        jdbc.getJdbcTemplate().execute("CREATE TRIGGER d_bulk_test BEFORE INSERT ON delivery FOR EACH ROW EXECUTE FUNCTION d_bulk_test_fail()");
        try {
            assertThatThrownBy(() -> bulk(b,b.ids())).isInstanceOf(org.springframework.dao.DataAccessException.class);
            assertThat(deliveries(b.f())).isZero();
        } finally {
            jdbc.getJdbcTemplate().execute("DROP TRIGGER d_bulk_test ON delivery");
            jdbc.getJdbcTemplate().execute("DROP FUNCTION d_bulk_test_fail()");
        }
        assertThat(bulk(b,b.ids())).isEqualTo(new RewardDeliveryViews.BulkDirectResult(3,0));
    }

    @Test void bulkHttpValidatesInputSecurityAndReturnsCounts() throws Exception {
        var b=bulkFixture(true);String url="/api/manage/projects/"+b.f().project()+"/rewards/bulk-direct";
        String body=om.writeValueAsString(new RewardDeliveryViews.BulkDirect(1000,b.ids()));
        mvc.perform(post(url).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isUnauthorized());
        mvc.perform(post(url).with(user(login(b.f().actor(),"USER"))).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isForbidden());
        long outsider=member(0);
        for (String role:List.of("USER","ADMIN")) mvc.perform(post(url).with(user(login(outsider,role))).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isForbidden());
        for (String ids:List.of("[]","null","[null]","[0]","[-1]","[1,1]"))
            mvc.perform(post(url).with(user(login(b.f().actor(),"USER"))).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"minAmount\":1000,\"pledgeIds\":"+ids+"}")).andExpect(status().isBadRequest());
        mvc.perform(post(url).with(user(login(b.f().actor(),"USER"))).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"minAmount\":0,\"pledgeIds\":[1]}")).andExpect(status().isBadRequest());
        mvc.perform(post(url).with(user(login(b.f().actor(),"USER"))).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk()).andExpect(jsonPath("$.done").value(3)).andExpect(jsonPath("$.skipped").value(0));
        mvc.perform(post(url).with(user(login(b.f().actor(),"USER"))).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk()).andExpect(jsonPath("$.done").value(0)).andExpect(jsonPath("$.skipped").value(3));
    }

    @Test void existingBMyPledgesApiShowsFailedCodeEditResendAndBulkDirectOnlyToOwner() throws Exception {
        var b=bulkFixture(true);var failed=create(b.f());
        assertBenefitInMyPledges(b.f().supporter(),b.f().pledge(),"FAILED","EMAIL","CODE-1");
        service.edit(b.f().actor(),b.f().project(),failed.deliveryId(),new RewardDeliveryViews.Edit("CODE-NEW",null,false));
        assertBenefitInMyPledges(b.f().supporter(),b.f().pledge(),"FAILED","EMAIL","CODE-NEW");
        service.resend(b.f().actor(),b.f().project(),failed.deliveryId());
        assertBenefitInMyPledges(b.f().supporter(),b.f().pledge(),"SENT","EMAIL","CODE-NEW");
        bulk(b,b.ids());
        assertBenefitInMyPledges(b.f().supporter(),b.ids().get(1),"DIRECT_DONE","DIRECT",null);
        mvc.perform(get("/api/me/pledges")).andExpect(status().isUnauthorized());
        for (long outsider:List.of(b.f().actor(),member(0))) mvc.perform(get("/api/me/pledges").with(user(login(outsider,"USER"))))
                .andExpect(status().isOk()).andExpect(content().json("[]"));
    }
    void assertBenefitInMyPledges(long member,long pledge,String status,String method,String code) throws Exception {
        var result=mvc.perform(get("/api/me/pledges").with(user(login(member,"USER"))))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        var rows=om.readTree(result);com.fasterxml.jackson.databind.JsonNode found=null;
        for (var row:rows) if (row.get("pledgeId").asLong()==pledge) found=row;
        assertThat(found).isNotNull();var benefit=found.get("benefits").get(0);
        assertThat(benefit.get("deliveryStatus").asText()).isEqualTo(status);
        assertThat(benefit.get("method").asText()).isEqualTo(method);
        if (code==null) assertThat(benefit.get("codeUrl").isNull()).isTrue();
        else assertThat(benefit.get("codeUrl").asText()).isEqualTo(code);
    }

    @Test void emailCreatesOneDeliveryAndImmutableHistoryBeforeSettlementPayout() {
        var f=fixture(false,true);long before=balance(f.supporter());
        var row=create(f);
        assertThat(row.pledgeId()).isEqualTo(f.pledge());assertThat(row.minAmount()).isEqualTo(1000);
        assertThat(row.amount()).isEqualTo(2000);assertThat(row.name()).isEqualTo("D integration");
        assertThat(row.pledgedAt()).isNotNull();assertThat(row.deliveredAt()).isNotNull();
        assertThat(row.method()).isEqualTo("EMAIL");assertThat(row.deliveryStatus()).isEqualTo("SENT");
        assertThat(row.codeUrl()).isEqualTo("CODE-1");assertThat(row.attempts()).isEqualTo(1);
        var log=jdbc.queryForMap("SELECT * FROM email_log WHERE delivery_id=:id",Map.of("id",row.deliveryId()));
        assertThat(log).containsEntry("attempt_no",1).containsEntry("result","SUCCESS").containsEntry("recipient_email",row.email());
        assertThat(log.get("subject").toString()).isEqualTo("[단국 Launch] D integration 리워드 안내");
        assertThat(log.get("body").toString()).contains("test","CODE-1","사이트의 내 후원에서도 확인할 수 있습니다");
        assertThat(jdbc.queryForObject("SELECT status FROM settlement WHERE project_id=:id",Map.of("id",f.project()),String.class)).isEqualTo("PENDING");
        assertThat(balance(f.supporter())).isEqualTo(before);
        assertThatThrownBy(() -> tx.executeWithoutResult(s -> jdbc.update("UPDATE email_log SET body='changed' WHERE delivery_id=:id",Map.of("id",row.deliveryId()))))
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
    }

    @Test void failedMailKeepsCodeAndResendAppendsSuccessfulAttempt() {
        var f=fixture(true,true);var first=create(f);
        assertThat(first.deliveryStatus()).isEqualTo("FAILED");assertThat(first.codeUrl()).isEqualTo("CODE-1");
        var retry=service.resend(f.actor(),f.project(),first.deliveryId());
        assertThat(retry.deliveryStatus()).isEqualTo("SENT");assertThat(retry.attempts()).isEqualTo(2);
        assertThat(jdbc.queryForList("SELECT result FROM email_log WHERE delivery_id=:id ORDER BY attempt_no",Map.of("id",first.deliveryId()),String.class))
                .containsExactly("FAILED","SUCCESS");
        assertThat(deliveries(f)).isEqualTo(1);
    }

    @Test void editWithoutResendPreservesHistoryAndOptionalResendUsesNewCode() {
        var f=fixture(false,true);var first=create(f);
        var edited=service.edit(f.actor(),f.project(),first.deliveryId(),new RewardDeliveryViews.Edit("CODE-2",null,false));
        assertThat(edited.codeUrl()).isEqualTo("CODE-2");assertThat(edited.memo()).isNull();
        assertThat(edited.deliveredAt()).isEqualTo(first.deliveredAt());assertThat(edited.attempts()).isEqualTo(1);
        var resent=service.edit(f.actor(),f.project(),first.deliveryId(),new RewardDeliveryViews.Edit("CODE-3","new",true));
        assertThat(resent.attempts()).isEqualTo(2);assertThat(resent.memo()).isEqualTo("new");
        assertThat(jdbc.queryForList("SELECT body FROM email_log WHERE delivery_id=:id ORDER BY attempt_no",Map.of("id",first.deliveryId()),String.class))
                .satisfiesExactly(a -> assertThat(a).contains("CODE-1"),b -> assertThat(b).contains("CODE-3"));
    }

    @Test void directHasNoEmailLogAndRejectsResendWithoutChangingData() {
        var f=fixture(false,true);
        var first=service.create(f.actor(),f.project(),new RewardDeliveryViews.Create(f.pledge(),1000,RewardDeliveryViews.Method.DIRECT,null,"external"));
        assertThat(first.deliveryStatus()).isEqualTo("DIRECT_DONE");assertThat(first.attempts()).isZero();
        error(() -> service.resend(f.actor(),f.project(),first.deliveryId()),SettleErrorCode.NOT_EMAIL_DELIVERY);
        error(() -> service.edit(f.actor(),f.project(),first.deliveryId(),new RewardDeliveryViews.Edit("changed","changed",true)),SettleErrorCode.NOT_EMAIL_DELIVERY);
        assertThat(jdbc.queryForObject("SELECT memo FROM delivery WHERE delivery_id=:id",Map.of("id",first.deliveryId()),String.class)).isEqualTo("external");
        assertThat(service.edit(f.actor(),f.project(),first.deliveryId(),new RewardDeliveryViews.Edit(null,"edited",false)).memo()).isEqualTo("edited");
        assertThat(logs(first.deliveryId())).isZero();
    }

    @Test void concurrentDuplicateCreatesOnlyOneDeliveryAndOneLog() throws Exception {
        var f=fixture(false,true);
        var results=Concurrency.run(2,i -> () -> create(f));
        assertThat(results.stream().filter(Concurrency.Result::ok).count()).isEqualTo(1);
        assertThat(results.stream().filter(r -> !r.ok()).findFirst().orElseThrow().error())
                .isInstanceOfSatisfying(BusinessException.class,e -> assertThat(e.code()).isEqualTo(SettleErrorCode.ALREADY_DELIVERED));
        long id=results.stream().filter(Concurrency.Result::ok).findFirst().orElseThrow().value().deliveryId();
        assertThat(deliveries(f)).isEqualTo(1);assertThat(logs(id)).isEqualTo(1);
        error(() -> create(f),SettleErrorCode.ALREADY_DELIVERED);
    }

    @Test void concurrentResendsSerializeAttemptNumbersWithoutOverwritingHistory() throws Exception {
        var f=fixture(true,true);var first=create(f);
        var results=Concurrency.run(2,i -> () -> service.resend(f.actor(),f.project(),first.deliveryId()));
        assertThat(results).allMatch(Concurrency.Result::ok);
        assertThat(jdbc.queryForList("SELECT attempt_no FROM email_log WHERE delivery_id=:id ORDER BY attempt_no",Map.of("id",first.deliveryId()),Integer.class))
                .containsExactly(1,2,3);
        assertThat(logs(first.deliveryId())).isEqualTo(3);assertThat(deliveries(f)).isEqualTo(1);
    }

    @Test void invalidTargetsAndProjectStatesAreRejectedAndReleasedIsIndependentOfPayout() {
        var ongoing=fixture(false,false);
        error(() -> create(ongoing),SettleErrorCode.REWARD_NOT_ALLOWED);
        jdbc.update("UPDATE project SET goal_amount=100000 WHERE project_id=:id",Map.of("id",ongoing.project()));
        expire(ongoing.project());closing.closeDueProjects();
        error(() -> create(ongoing),SettleErrorCode.REWARD_NOT_ALLOWED);
        var f=fixture(false,true);var other=fixture(false,true);
        error(() -> service.create(f.actor(),f.project(),email(other,"foreign")),CommonErrorCode.NOT_FOUND);
        error(() -> service.create(f.actor(),f.project(),new RewardDeliveryViews.Create(f.pledge(),9999,RewardDeliveryViews.Method.EMAIL,"code",null)),CommonErrorCode.NOT_FOUND);
        jdbc.update("UPDATE project SET status='RELEASED',released_at=clock_timestamp() WHERE project_id=:id",Map.of("id",f.project()));
        assertThat(create(f).deliveryStatus()).isEqualTo("SENT");
    }

    @Test void canceledPledgeAndCanceledBenefitCannotReceiveRewards() {
        var f=fixture(false,false);
        cancelFacade.cancel(new kr.ac.dankook.launch.pledge.CancelTxService.CancelCommand(f.supporter(),f.pledge(),key()));
        pledge(f.supporter(),f.project(),2000,true);
        expire(f.project());closing.closeDueProjects();
        error(() -> create(f),SettleErrorCode.REWARD_NOT_ALLOWED);
        var granted=fixture(false,true);
        // Corrupt eligibility only inside a rolled-back test transaction; financial state remains unchanged.
        assertThatThrownBy(() -> tx.executeWithoutResult(s -> {
            jdbc.update("UPDATE pledge_benefit SET status='CANCELED' WHERE pledge_id=:id",Map.of("id",granted.pledge()));
            create(granted);
        })).isInstanceOfSatisfying(BusinessException.class,e -> assertThat(e.code()).isEqualTo(SettleErrorCode.REWARD_NOT_ALLOWED));
        assertThat(deliveries(granted)).isZero();
    }

    @Test void logInsertFailureRollsBackCreationAndEditResendTogether() {
        var f=fixture(false,true);var first=create(f);var fresh=fixture(false,true);
        jdbc.getJdbcTemplate().execute("CREATE FUNCTION d_reward_test_fail_log() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RAISE EXCEPTION 'test email log failure'; END $$");
        jdbc.getJdbcTemplate().execute("CREATE TRIGGER d_reward_test_log BEFORE INSERT ON email_log FOR EACH ROW EXECUTE FUNCTION d_reward_test_fail_log()");
        try {
            assertThatThrownBy(() -> create(fresh)).isInstanceOf(org.springframework.dao.DataAccessException.class);
            assertThat(deliveries(fresh)).isZero();
            assertThatThrownBy(() -> service.edit(f.actor(),f.project(),first.deliveryId(),new RewardDeliveryViews.Edit("rollback","rollback",true)))
                    .isInstanceOf(org.springframework.dao.DataAccessException.class);
            assertThat(jdbc.queryForObject("SELECT code_url FROM delivery WHERE delivery_id=:id",Map.of("id",first.deliveryId()),String.class)).isEqualTo("CODE-1");
            assertThat(logs(first.deliveryId())).isEqualTo(1);
        } finally {
            jdbc.getJdbcTemplate().execute("DROP TRIGGER d_reward_test_log ON email_log");
            jdbc.getJdbcTemplate().execute("DROP FUNCTION d_reward_test_fail_log()");
        }
        assertThat(create(fresh).attempts()).isEqualTo(1);
    }

    @Test void apiContractsEnforceMembershipCsrfInputsAndProjectScopedDeliveryIds() throws Exception {
        var f=fixture(false,true);var other=fixture(false,true);long outsider=member(0);
        String url="/api/manage/projects/"+f.project()+"/rewards";
        String body=om.writeValueAsString(email(f,"CODE-API"));
        mvc.perform(post(url).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isUnauthorized());
        mvc.perform(post(url).with(user(login(f.actor(),"USER"))).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isForbidden());
        for (String role : List.of("USER","ADMIN")) mvc.perform(post(url).with(user(login(outsider,role))).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden());
        for (String invalid : List.of(" ","x".repeat(501))) mvc.perform(post(url).with(user(login(f.actor(),"USER"))).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(om.writeValueAsString(email(f,invalid)))).andExpect(status().isBadRequest());
        String response=mvc.perform(post(url).with(user(login(f.actor(),"USER"))).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.pledgeId").value(f.pledge()))
                .andExpect(jsonPath("$.deliveryStatus").value("SENT")).andExpect(jsonPath("$.attempts").value(1))
                .andReturn().getResponse().getContentAsString();
        long id=om.readTree(response).get("deliveryId").asLong();
        mvc.perform(post(url).with(user(login(f.actor(),"USER"))).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ALREADY_DELIVERED"));
        mvc.perform(put(url+"/"+id).with(user(login(f.actor(),"USER"))).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"codeUrl\":\"NEW\",\"memo\":null,\"resend\":false}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.codeUrl").value("NEW")).andExpect(jsonPath("$.attempts").value(1));
        mvc.perform(post(url+"/"+id+"/resend").with(user(login(f.actor(),"USER"))).with(csrf()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.attempts").value(2));
        for (var request : List.of(post("/api/manage/projects/"+other.project()+"/rewards/"+id+"/resend"),
                put("/api/manage/projects/"+other.project()+"/rewards/"+id).contentType(MediaType.APPLICATION_JSON).content("{\"codeUrl\":\"x\",\"resend\":false}")))
            mvc.perform(request.with(user(login(other.actor(),"USER"))).with(csrf())).andExpect(status().isNotFound());
        jdbc.update("UPDATE team_member SET status='LEFT',left_at=clock_timestamp() WHERE member_id=:id",Map.of("id",f.actor()));
        mvc.perform(post(url+"/"+id+"/resend").with(user(login(f.actor(),"USER"))).with(csrf())).andExpect(status().isForbidden());
    }
}
