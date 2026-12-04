package kr.ac.dankook.launch.settle.settlement;

import java.math.*;
import java.util.*;
import kr.ac.dankook.launch.common.code.TransferType;
import kr.ac.dankook.launch.common.error.*;
import kr.ac.dankook.launch.common.port.*;
import kr.ac.dankook.launch.settle.FaultInjector;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

@Service
public class SettlementWorker {
    public enum Outcome { PAID, ALREADY_PAID, SKIPPED_FAILED }
    private final SettlementRepository repository;
    private final ObjectProvider<TeamAuthorization> teams;
    private final WalletService wallets;
    private final LedgerService ledger;
    private final FaultInjector faults;
    public SettlementWorker(SettlementRepository repository, ObjectProvider<TeamAuthorization> teams,
                            WalletService wallets, LedgerService ledger, FaultInjector faults) {
        this.repository=repository; this.teams=teams; this.wallets=wallets; this.ledger=ledger; this.faults=faults;
    }
    @Transactional(propagation=Propagation.MANDATORY)
    public Outcome pay(long id, boolean includeFailed) {
        var target=repository.target(id);
        var s=repository.lock(target);
        if ("PAID".equals(s.status())) return Outcome.ALREADY_PAID;
        if (!includeFailed && "FAILED".equals(s.status())) return Outcome.SKIPPED_FAILED;
        if (!("SUCCEEDED".equals(s.projectStatus()) || "RELEASED".equals(s.projectStatus()))
                || s.gross()!=s.confirmed() || s.fee()+s.net()!=s.gross()
                || BigDecimal.valueOf(s.gross()).multiply(s.rate()).setScale(0,RoundingMode.FLOOR).longValueExact()!=s.fee()
                || !repository.validItems(target,s.gross())) throw new BusinessException(CommonErrorCode.INVALID_STATE);
        TeamAuthorization authorization=teams.getIfAvailable();
        if (authorization==null) throw new BusinessException(CommonErrorCode.BUSY);
        long recipient=authorization.currentLeaderOf(target.teamId());
        long source=wallets.projectWalletId(target.projectId());
        if (wallets.balanceOf(source)!=s.gross()) throw new BusinessException(CommonErrorCode.INVALID_STATE);
        faults.beforePayout(id);
        var cause=TransferCause.settlement(id);
        List<TransferCommand> commands=new ArrayList<>();
        if (s.fee()>0) commands.add(new TransferCommand(TransferType.FEE,source,wallets.platformWalletId(),s.fee(),cause));
        commands.add(new TransferCommand(TransferType.PAYOUT,source,wallets.memberWalletId(recipient),s.net(),cause));
        ledger.moveAll(commands);
        repository.paid(id,recipient);
        if (wallets.balanceOf(source)!=0) throw new BusinessException(CommonErrorCode.INVALID_STATE);
        return Outcome.PAID;
    }
}
