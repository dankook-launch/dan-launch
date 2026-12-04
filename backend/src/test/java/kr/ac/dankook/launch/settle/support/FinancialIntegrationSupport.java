package kr.ac.dankook.launch.settle.support;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import kr.ac.dankook.launch.common.code.*;
import kr.ac.dankook.launch.common.port.*;
import kr.ac.dankook.launch.pledge.*;
import kr.ac.dankook.launch.pledge.PledgeTxService.PledgeCommand;
import kr.ac.dankook.launch.support.IntegrationTestSupport;
import kr.ac.dankook.launch.wallet.ChargeFacade;
import org.junit.jupiter.api.AfterEach;
import org.springframework.beans.factory.annotation.Autowired;

/** A가 제공하지 않은 회원/팀/프로젝트만 SQL로 준비. 금전은 실제 B/C/D 서비스를 사용한다. */
public abstract class FinancialIntegrationSupport extends IntegrationTestSupport {
    @Autowired protected WalletService wallets;
    @Autowired protected PaymentService payments;
    @Autowired protected LedgerService ledger;
    @Autowired protected RefundService refunds;
    @Autowired protected ChargeFacade charges;
    @Autowired protected PledgeTxService pledges;
    @Autowired protected CancelTxService cancellations;
    @Autowired protected CancelFacade cancelFacade;

    protected String key() { return UUID.randomUUID().toString(); }

    protected long member(long balance) {
        long id = tx.execute(s -> {
            long created = jdbc.queryForObject("""
                    INSERT INTO member(email,password_hash,name,privacy_consent_at)
                    VALUES (:email,'test','D integration',clock_timestamp()) RETURNING member_id
                    """, Map.of("email", key()+"@test.local"), Long.class);
            wallets.createMemberWallet(created);
            return created;
        });
        if (balance > 0) charges.charge(id, balance, key());
        return id;
    }

    protected long project(long goal, boolean limitedBenefit) {
        return tx.execute(s -> {
            long team = jdbc.queryForObject("INSERT INTO team(name) VALUES ('D integration') RETURNING team_id", Map.of(), Long.class);
            long id = jdbc.queryForObject("""
                    INSERT INTO project(team_id,name,tagline,category,image_url,video_url,
                        problem_description,progress_stage,goal_amount,start_at,end_at,
                        release_due_date,status,benefit_policy)
                    VALUES (:team,'D integration','test','DIGITAL','image','video','problem','BETA',:goal,
                        clock_timestamp()-interval '1 day',clock_timestamp()+interval '1 day',
                        current_date+30,'ONGOING','CUMULATIVE') RETURNING project_id
                    """, Map.of("team", team, "goal", goal), Long.class);
            wallets.createProjectWallet(id);
            if (limitedBenefit) jdbc.update("""
                    INSERT INTO benefit(project_id,min_amount,name,description,capacity,remaining)
                    VALUES (:id,1000,'test','test',10,10)
                    """, Map.of("id", id));
            return id;
        });
    }

    protected long regFee(long member, long project) {
        return tx.execute(s -> {
            long payment = payments.create(member, PaymentType.REG_FEE, 10000, project, null);
            ledger.move(TransferType.REG_FEE, wallets.memberWalletId(member), wallets.platformWalletId(),
                    10000, TransferCause.payment(payment));
            return payment;
        });
    }

    protected PledgeViews.PledgeResult pledge(long member, long project, long amount, boolean benefit) {
        return pledges.pledge(new PledgeCommand(member, project, amount, benefit ? List.of(1000L) : List.of(), key()));
    }

    protected void expire(long project) {
        jdbc.update("UPDATE project SET end_at=clock_timestamp()-interval '1 second' WHERE project_id=:id", Map.of("id", project));
    }

    protected long balance(long member) { return wallets.balanceOf(wallets.memberWalletId(member)); }
    protected long paymentOf(long pledge) {
        return count("SELECT payment_id FROM payment WHERE pledge_id=:id", Map.of("id", pledge));
    }
    protected String pledgeStatus(long pledge) {
        return jdbc.queryForObject("SELECT status FROM pledge WHERE pledge_id=:id", Map.of("id", pledge), String.class);
    }

    @AfterEach
    void verifyRealLedgerIntegrity() throws Exception { assertIntegrity(); }
}
