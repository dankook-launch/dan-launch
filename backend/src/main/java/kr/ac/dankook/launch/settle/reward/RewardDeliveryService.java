package kr.ac.dankook.launch.settle.reward;

import java.util.HashSet;
import kr.ac.dankook.launch.common.error.*;
import kr.ac.dankook.launch.common.port.TeamAuthorization;
import kr.ac.dankook.launch.settle.SettleErrorCode;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class RewardDeliveryService {
    private final RewardDeliveryRepository repository;
    private final ObjectProvider<TeamAuthorization> teams;
    private final MockMailSender mail;
    public RewardDeliveryService(RewardDeliveryRepository repository, ObjectProvider<TeamAuthorization> teams, MockMailSender mail) {
        this.repository=repository; this.teams=teams; this.mail=mail;
    }
    public RewardDeliveryViews.Row create(long memberId, long projectId, RewardDeliveryViews.Create input) {
        if (input == null || input.pledgeId()<=0 || input.minAmount()<=0 || input.method()==null) invalid();
        validate(input.method().name(),input.codeUrl(),input.memo());
        var project = authorizeAndLock(memberId,projectId);
        var recipient = repository.lockRecipient(projectId,input.pledgeId(),input.minAmount());
        boolean email = input.method()==RewardDeliveryViews.Method.EMAIL;
        String subject = subject(project.name());
        String body = body(recipient.benefitName(),input.codeUrl());
        var result = email ? mail.send(recipient.email(),subject,body,1) : null;
        long id = repository.insert(projectId,memberId,input,email ? status(result) : "DIRECT_DONE")
                .orElseThrow(() -> new BusinessException(SettleErrorCode.ALREADY_DELIVERED));
        if (email) repository.log(id,1,recipient.email(),subject,body,result);
        return repository.row(projectId,id);
    }
    public RewardDeliveryViews.Row resend(long memberId, long projectId, long deliveryId) {
        var project = authorizeAndLock(memberId,projectId);
        var locked = lockDelivery(projectId,deliveryId);
        requireEmail(locked.delivery());
        send(memberId,project,locked.recipient(),locked.delivery());
        return repository.row(projectId,deliveryId);
    }
    public RewardDeliveryViews.BulkDirectResult bulkDirect(long memberId, long projectId,
                                                          RewardDeliveryViews.BulkDirect input) {
        if (input==null || input.minAmount()<=0 || input.pledgeIds()==null || input.pledgeIds().isEmpty()) invalid();
        if (input.pledgeIds().stream().anyMatch(id -> id==null || id<=0)
                || new HashSet<>(input.pledgeIds()).size()!=input.pledgeIds().size()) invalid();
        authorizeAndLock(memberId,projectId);
        var ids = input.pledgeIds().stream().sorted().toList();
        // Lock every pledge before any benefit/delivery. Opposite input order cannot invert locks.
        for (long id : ids) repository.lockPledge(projectId,id);
        for (long id : ids) repository.lockBenefit(projectId,id,input.minAmount());
        int done = 0;
        for (long id : ids) {
            var target = new RewardDeliveryViews.Create(id,input.minAmount(),RewardDeliveryViews.Method.DIRECT,null,null);
            if (repository.insert(projectId,memberId,target,"DIRECT_DONE").isPresent()) done++;
        }
        return new RewardDeliveryViews.BulkDirectResult(done,ids.size()-done);
    }
    public RewardDeliveryViews.Row edit(long memberId, long projectId, long deliveryId, RewardDeliveryViews.Edit input) {
        if (input==null || input.resend()==null) invalid();
        var project = authorizeAndLock(memberId,projectId);
        var locked = lockDelivery(projectId,deliveryId);
        validate(locked.delivery().method(),input.codeUrl(),input.memo());
        if (input.resend()) requireEmail(locked.delivery()); // reject before modifying DIRECT data
        repository.edit(deliveryId,input);
        if (input.resend()) send(memberId,project,locked.recipient(),repository.delivery(projectId,deliveryId,true));
        return repository.row(projectId,deliveryId);
    }
    private RewardDeliveryRepository.Project authorizeAndLock(long memberId, long projectId) {
        if (memberId<=0 || projectId<=0) invalid();
        TeamAuthorization authorization = teams.getIfAvailable();
        if (authorization==null) throw new BusinessException(CommonErrorCode.BUSY);
        long team = authorization.requireProjectMember(memberId,projectId);
        // team -> project -> pledge -> pledge_benefit -> delivery. Recheck membership after team lock.
        repository.lockTeam(team);
        if (authorization.requireProjectMember(memberId,projectId)!=team) throw new BusinessException(CommonErrorCode.INVALID_STATE);
        var project = repository.lockProject(projectId,team);
        if (!"SUCCEEDED".equals(project.status()) && !"RELEASED".equals(project.status()))
            throw new BusinessException(SettleErrorCode.REWARD_NOT_ALLOWED);
        return project;
    }
    private Locked lockDelivery(long projectId, long id) {
        if (id<=0) invalid();
        var target = repository.delivery(projectId,id,false);
        var recipient = repository.lockRecipient(projectId,target.pledgeId(),target.minAmount());
        var delivery = repository.delivery(projectId,id,true);
        if (delivery.pledgeId()!=target.pledgeId() || delivery.minAmount()!=target.minAmount())
            throw new BusinessException(CommonErrorCode.INVALID_STATE);
        return new Locked(recipient,delivery);
    }
    private void send(long memberId, RewardDeliveryRepository.Project project, RewardDeliveryRepository.Recipient recipient,
                      RewardDeliveryRepository.Delivery delivery) {
        validate(delivery.method(),delivery.codeUrl(),delivery.memo());
        int attempt = repository.nextAttempt(delivery.id());
        String subject = subject(project.name()), body = body(recipient.benefitName(),delivery.codeUrl());
        var result = mail.send(recipient.email(),subject,body,attempt);
        repository.log(delivery.id(),attempt,recipient.email(),subject,body,result);
        repository.sent(delivery.id(),memberId,status(result));
    }
    private static String subject(String name) { return "[단국 Launch] "+name+" 리워드 안내"; }
    private static String body(String benefit, String code) {
        return "혜택: "+benefit+"\n코드/링크: "+code+"\n사이트의 내 후원에서도 확인할 수 있습니다";
    }
    private static String status(MockMailSender.Result r) { return r==MockMailSender.Result.SUCCESS ? "SENT" : "FAILED"; }
    private static void requireEmail(RewardDeliveryRepository.Delivery d) {
        if (!"EMAIL".equals(d.method())) throw new BusinessException(SettleErrorCode.NOT_EMAIL_DELIVERY);
    }
    private static void validate(String method, String code, String memo) {
        if ((code!=null && code.length()>500) || (memo!=null && memo.length()>500)
                || ("EMAIL".equals(method) && (code==null || code.isBlank()))) invalid();
    }
    private static void invalid() { throw new BusinessException(CommonErrorCode.INVALID_INPUT); }
    private record Locked(RewardDeliveryRepository.Recipient recipient, RewardDeliveryRepository.Delivery delivery) {}
}
