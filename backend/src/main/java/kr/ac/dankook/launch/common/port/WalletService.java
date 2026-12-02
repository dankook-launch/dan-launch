package kr.ac.dankook.launch.common.port;

import java.util.*;
import kr.ac.dankook.launch.common.code.*;

public interface WalletService {
  long createMemberWallet(long memberId); // @Transactional(MANDATORY). C-01: 회원가입 트랜잭션 안에서 A가 호출

  long createProjectWallet(long projectId); // @Transactional(MANDATORY). A-09: 이미 있으면 기존 id 반환

  long memberWalletId(long memberId);

  long projectWalletId(long projectId);

  long platformWalletId();

  long balanceOf(long walletId); // 잠금 없는 조회 (화면 표시용)
}
