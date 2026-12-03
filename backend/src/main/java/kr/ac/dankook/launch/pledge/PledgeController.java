package kr.ac.dankook.launch.pledge;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import kr.ac.dankook.launch.common.security.LoginMember;
import kr.ac.dankook.launch.common.web.RequestKeys;
import kr.ac.dankook.launch.pledge.CancelTxService.CancelCommand;
import kr.ac.dankook.launch.pledge.PledgeTxService.PledgeCommand;
import kr.ac.dankook.launch.pledge.PledgeViews.CancelResult;
import kr.ac.dankook.launch.pledge.PledgeViews.MyPledge;
import kr.ac.dankook.launch.pledge.PledgeViews.PledgePreview;
import kr.ac.dankook.launch.pledge.PledgeViews.PledgeRequest;
import kr.ac.dankook.launch.pledge.PledgeViews.PledgeResult;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 로그인 필요 (/api/** authenticated). */
@RestController
@RequestMapping("/api")
@Tag(name = "B 후원")
public class PledgeController {
  private final ProjectQueryService queries;
  private final PledgeFacade pledges;
  private final PledgeTxService pledgeTx;
  private final CancelFacade cancels;
  private final MyPledgeQueryService myPledges;

  public PledgeController(
      ProjectQueryService queries,
      PledgeFacade pledges,
      PledgeTxService pledgeTx,
      CancelFacade cancels,
      MyPledgeQueryService myPledges) {
    this.queries = queries;
    this.pledges = pledges;
    this.pledgeTx = pledgeTx;
    this.cancels = cancels;
    this.myPledges = myPledges;
  }

  @GetMapping("/projects/{projectId:[0-9]+}/pledge-preview")
  @Operation(summary = "[B-02] 후원 확인 화면 미리보기 (잔액 포함)")
  public PledgePreview pledgePreview(
      @PathVariable long projectId,
      @RequestParam long amount,
      @AuthenticationPrincipal LoginMember me) {
    return queries.pledgePreview(projectId, amount, me);
  }

  @PostMapping("/projects/{projectId:[0-9]+}/pledges")
  @Operation(summary = "[B-03] 후원 확정 (Idempotency-Key 필수)")
  public ResponseEntity<PledgeResult> pledge(
      @PathVariable long projectId,
      @RequestHeader(value = RequestKeys.HEADER, required = false) String requestKey,
      @Valid @RequestBody PledgeRequest body,
      @AuthenticationPrincipal LoginMember me) {
    String key = RequestKeys.require(requestKey);
    PledgeResult result =
        pledges.pledge(
            new PledgeCommand(
                me.memberId(), projectId, body.amount(), body.expectedMinAmounts(), key));
    return ResponseEntity.status(result.replay() ? HttpStatus.OK : HttpStatus.CREATED)
        .body(result);
  }

  @GetMapping("/pledges/{pledgeId:[0-9]+}")
  @Operation(summary = "[B-03] 후원 결과 (본인)")
  public PledgeResult pledgeResult(
      @PathVariable long pledgeId, @AuthenticationPrincipal LoginMember me) {
    return pledgeTx.find(pledgeId, me.memberId());
  }

  @GetMapping("/me/pledges")
  @Operation(summary = "[B-08] 내 후원 (환불·리워드 표시 D-10)")
  public List<MyPledge> myPledges(@AuthenticationPrincipal LoginMember me) {
    return myPledges.myPledges(me.memberId());
  }

  @PostMapping("/me/pledges/{pledgeId:[0-9]+}/cancel")
  @Operation(summary = "[B-07] 후원 취소 (Idempotency-Key 필수)")
  public CancelResult cancel(
      @PathVariable long pledgeId,
      @RequestHeader(value = RequestKeys.HEADER, required = false) String requestKey,
      @AuthenticationPrincipal LoginMember me) {
    String key = RequestKeys.require(requestKey);
    return cancels.cancel(new CancelCommand(me.memberId(), pledgeId, key));
  }
}
