package kr.ac.dankook.launch.settle.reward;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.nio.charset.StandardCharsets;
import java.util.*;
import kr.ac.dankook.launch.common.error.BusinessException;
import kr.ac.dankook.launch.common.security.LoginMember;
import kr.ac.dankook.launch.pledge.PledgeTxService;
import kr.ac.dankook.launch.settle.SettleErrorCode;
import kr.ac.dankook.launch.settle.closing.ClosingService;
import kr.ac.dankook.launch.settle.refund.RefundBatchService;
import kr.ac.dankook.launch.settle.support.FinancialIntegrationSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;

@Import(RewardDeliveryIntegrationTest.TeamConfig.class)
class RewardQueryIntegrationTest extends FinancialIntegrationSupport {
    @Autowired RewardQueryService query;
    @Autowired RewardDeliveryService deliveries;
    @Autowired ClosingService closing;
    @Autowired RefundBatchService batches;
    record Fixture(long actor,long supporter,long project,List<Long> ids) {}

    Fixture fixture(int count,long goal) {
        long actor=member(0),supporter=member(30000),project=project(goal,true);
        jdbc.update("INSERT INTO team_member(team_id,member_id,role,status) SELECT team_id,:member,'MEMBER','ACTIVE' FROM project WHERE project_id=:id",
                Map.of("member",actor,"id",project));
        var ids=new ArrayList<Long>();
        for(int i=0;i<count;i++) ids.add(pledge(supporter,project,2000,true).pledgeId());
        return new Fixture(actor,supporter,project,ids);
    }
    void close(Fixture f) { expire(f.project());closing.closeDueProjects(); }
    LoginMember login(long id,String role) { return new LoginMember(id,"test@test.local","테스트",role,"x"); }
    List<RewardDeliveryViews.Row> list(Fixture f,RewardQueryService.Filter filter) { return query.list(f.actor(),f.project(),1000,filter); }
    String csv(Fixture f) { return new String(query.csv(f.actor(),f.project(),1000),StandardCharsets.UTF_8); }
    String base(Fixture f) { return "/api/manage/projects/"+f.project(); }

    @Test void ongoingAllowsReadOnlyAndUndeliveredFieldsAreNull() throws Exception {
        var f=fixture(2,1000);var groups=query.groups(f.actor(),f.project());
        assertThat(groups.rewardEnabled()).isFalse();
        assertThat(groups.groups()).containsExactly(new RewardQueryService.Group(1000,"test",2,2));
        assertThat(list(f,RewardQueryService.Filter.ALL)).hasSize(2).allSatisfy(r -> {
            assertThat(r.deliveryId()).isNull();assertThat(r.deliveryStatus()).isNull();
            assertThat(r.method()).isNull();assertThat(r.codeUrl()).isNull();assertThat(r.deliveredAt()).isNull();
            assertThat(r.attempts()).isZero();
        });
        mvc.perform(get(base(f)+"/rewards").param("minAmount","1000").with(user(login(f.actor(),"USER"))))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].deliveryId").isEmpty())
                .andExpect(jsonPath("$[0].attempts").value(0));
        assertThat(csv(f)).contains("UNDELIVERED");
        assertThatThrownBy(() -> deliveries.create(f.actor(),f.project(),
                new RewardDeliveryViews.Create(f.ids().getFirst(),1000,RewardDeliveryViews.Method.DIRECT,null,null)))
                .isInstanceOfSatisfying(BusinessException.class,e -> assertThat(e.code()).isEqualTo(SettleErrorCode.REWARD_NOT_ALLOWED));
        assertThat(count("SELECT count(*) FROM delivery WHERE project_id=:id",Map.of("id",f.project()))).isZero();
    }

    @Test void successFiltersCountsTieOrderingAndReleasedRetainRows() throws Exception {
        var f=fixture(4,1000);
        jdbc.update("UPDATE member SET email=:email WHERE member_id=:id",Map.of("id",f.supporter(),"email",key()+"+fail@test.local"));
        jdbc.update("UPDATE pledge SET pledged_at='2026-01-01T00:00:00Z' WHERE project_id=:id",Map.of("id",f.project()));
        close(f);
        deliveries.create(f.actor(),f.project(),new RewardDeliveryViews.Create(f.ids().get(0),1000,RewardDeliveryViews.Method.EMAIL,"FAILED-CODE",null));
        var sent=deliveries.create(f.actor(),f.project(),new RewardDeliveryViews.Create(f.ids().get(1),1000,RewardDeliveryViews.Method.EMAIL,"SENT-CODE",null));
        deliveries.resend(f.actor(),f.project(),sent.deliveryId());
        deliveries.bulkDirect(f.actor(),f.project(),new RewardDeliveryViews.BulkDirect(1000,List.of(f.ids().get(2))));
        var group=query.groups(f.actor(),f.project());assertThat(group.rewardEnabled()).isTrue();
        assertThat(group.groups()).containsExactly(new RewardQueryService.Group(1000,"test",4,1));
        assertThat(list(f,RewardQueryService.Filter.ALL)).extracting(RewardDeliveryViews.Row::pledgeId).containsExactlyElementsOf(f.ids());
        var filters=List.of(RewardQueryService.Filter.FAILED,RewardQueryService.Filter.SENT,RewardQueryService.Filter.DIRECT_DONE,RewardQueryService.Filter.UNDELIVERED);
        for(int i=0;i<filters.size();i++) assertThat(list(f,filters.get(i))).extracting(RewardDeliveryViews.Row::pledgeId).containsExactly(f.ids().get(i));
        assertThat(list(f,RewardQueryService.Filter.SENT).getFirst().attempts()).isEqualTo(2);
        assertThat(list(f,RewardQueryService.Filter.FAILED).getFirst().codeUrl()).isEqualTo("FAILED-CODE");
        mvc.perform(get(base(f)+"/rewards/groups").with(user(login(f.actor(),"USER"))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.rewardEnabled").value(true))
                .andExpect(jsonPath("$.groups[0].undelivered").value(1));
        mvc.perform(get(base(f)+"/rewards").param("minAmount","1000").param("filter","SENT").with(user(login(f.actor(),"USER"))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].attempts").value(2));
        jdbc.update("UPDATE project SET status='RELEASED',released_at=clock_timestamp() WHERE project_id=:id",Map.of("id",f.project()));
        assertThat(query.groups(f.actor(),f.project()).rewardEnabled()).isTrue();
        assertThat(list(f,RewardQueryService.Filter.ALL)).hasSize(4);
    }

    @Test void groupBoundariesCancellationAndGrantStatusAreRespected() {
        var f=fixture(2,1000);
        jdbc.update("INSERT INTO benefit(project_id,min_amount,name,description) VALUES (:id,3000,'higher','test'),(:id,9000,'empty','test')",Map.of("id",f.project()));
        pledges.pledge(new PledgeTxService.PledgeCommand(f.supporter(),f.project(),4000,List.of(1000L,3000L),key()));
        cancelFacade.cancel(new kr.ac.dankook.launch.pledge.CancelTxService.CancelCommand(f.supporter(),f.ids().getFirst(),key()));
        var groups=query.groups(f.actor(),f.project()).groups();
        assertThat(groups).containsExactly(new RewardQueryService.Group(1000,"test",2,2),new RewardQueryService.Group(3000,"higher",1,1));
        assertThat(query.list(f.actor(),f.project(),3000,RewardQueryService.Filter.ALL)).hasSize(1);
        assertThat(query.list(f.actor(),f.project(),9999,RewardQueryService.Filter.ALL)).isEmpty();
        tx.executeWithoutResult(s -> {
            jdbc.update("UPDATE pledge_benefit SET status='CANCELED' WHERE pledge_id=:id",Map.of("id",f.ids().get(1)));
            assertThat(list(f,RewardQueryService.Filter.ALL)).hasSize(1);
            s.setRollbackOnly();
        });
    }

    @Test void failedProjectRemainsEmptyBeforeAndAfterRefund() {
        var f=fixture(1,1000000);close(f);
        assertEmpty(f);
        batches.runPending();
        assertThat(pledgeStatus(f.ids().getFirst())).isEqualTo("REFUNDED");
        assertEmpty(f);
    }

    @Test void prelaunchAndRejectedStatesAreEmpty() {
        var f=fixture(0,1000);
        for(String state:List.of("DRAFT","IN_REVIEW","APPROVED","REJECTED")) {
            jdbc.update("UPDATE project SET status=:status WHERE project_id=:id",Map.of("status",state,"id",f.project()));
            assertEmpty(f);
        }
    }
    void assertEmpty(Fixture f) {
        assertThat(query.groups(f.actor(),f.project())).isEqualTo(new RewardQueryService.Groups(false,List.of()));
        assertThat(list(f,RewardQueryService.Filter.ALL)).isEmpty();
        assertThat(csv(f)).isEqualTo("\uFEFF이름,이메일,후원금액,후원일,혜택,지급상태,코드/링크\r\n");
    }

    @Test void csvHasUtf8BomHeadersOrderEscapingAndFormulaNeutralization() throws Exception {
        var f=fixture(2,1000);
        jdbc.update("UPDATE member SET name=:name WHERE member_id=:id",Map.of("id",f.supporter(),"name","김,\"유찬\"\n둘째줄"));
        jdbc.update("UPDATE benefit SET name=:name WHERE project_id=:id",Map.of("id",f.project(),"name","  =1+1"));
        close(f);
        deliveries.create(f.actor(),f.project(),new RewardDeliveryViews.Create(f.ids().getFirst(),1000,RewardDeliveryViews.Method.EMAIL,"=HYPERLINK(\"x\")",null));
        var response=mvc.perform(get(base(f)+"/rewards.csv").param("minAmount","1000").with(user(login(f.actor(),"USER"))))
                .andExpect(status().isOk()).andExpect(content().contentType("text/csv;charset=UTF-8"))
                .andExpect(header().string("Content-Disposition","attachment; filename=\"rewards_"+f.project()+"_1000.csv\""))
                .andExpect(header().string("Cache-Control","no-store")).andReturn().getResponse();
        byte[] bytes=response.getContentAsByteArray();
        assertThat(Arrays.copyOf(bytes,3)).containsExactly((byte)0xEF,(byte)0xBB,(byte)0xBF);
        String csv=new String(bytes,StandardCharsets.UTF_8);
        assertThat(csv).startsWith("\uFEFF이름,이메일,후원금액,후원일,혜택,지급상태,코드/링크\r\n")
                .contains("\"김,\"\"유찬\"\"\n둘째줄\"")
                .contains("\"'  =1+1\"").contains("\"'=HYPERLINK(\"\"x\"\")\"")
                .endsWith("\"UNDELIVERED\",\"\"\r\n");
        assertThat(list(f,RewardQueryService.Filter.ALL).getFirst().codeUrl()).isEqualTo("=HYPERLINK(\"x\")");
        assertThat(list(f,RewardQueryService.Filter.ALL).getFirst().name()).isEqualTo("김,\"유찬\"\n둘째줄");
    }

    @Test void allReadEndpointsEnforceMembershipNotAdminAndValidateParameters() throws Exception {
        var f=fixture(1,1000);var other=fixture(1,1000);long outsider=member(0);
        for(String path:List.of("/rewards/groups","/rewards?minAmount=1000","/rewards.csv?minAmount=1000")) {
            mvc.perform(get(base(f)+path)).andExpect(status().isUnauthorized());
            for(String role:List.of("USER","ADMIN")) mvc.perform(get(base(f)+path).with(user(login(outsider,role))))
                    .andExpect(status().isForbidden());
            mvc.perform(get(base(other)+path).with(user(login(f.actor(),"USER")))).andExpect(status().isForbidden());
            mvc.perform(get("/api/manage/projects/9223372036854775807"+path).with(user(login(f.actor(),"USER"))))
                    .andExpect(status().isNotFound());
        }
        for(String path:List.of("/rewards","/rewards.csv","/rewards?minAmount=0","/rewards.csv?minAmount=-1",
                "/rewards?minAmount=bad","/rewards?minAmount=1000&filter=UNKNOWN"))
            mvc.perform(get(base(f)+path).with(user(login(f.actor(),"USER")))).andExpect(status().isBadRequest());
        jdbc.update("UPDATE team_member SET status='LEFT',left_at=clock_timestamp() WHERE member_id=:id",Map.of("id",f.actor()));
        for(String path:List.of("/rewards/groups","/rewards?minAmount=1000","/rewards.csv?minAmount=1000"))
            mvc.perform(get(base(f)+path).with(user(login(f.actor(),"USER")))).andExpect(status().isForbidden());
    }
}
