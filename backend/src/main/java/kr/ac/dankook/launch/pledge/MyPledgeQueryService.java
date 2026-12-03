package kr.ac.dankook.launch.pledge;

import java.util.List;
import kr.ac.dankook.launch.pledge.PledgeViews.MyPledge;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** B-08 내 후원 + D-10 환불·리워드 표시. */
@Service
public class MyPledgeQueryService {
  private final PledgeRepository repo;

  public MyPledgeQueryService(PledgeRepository repo) {
    this.repo = repo;
  }

  @Transactional(readOnly = true)
  public List<MyPledge> myPledges(long memberId) {
    return repo.findMyPledges(memberId);
  }
}
