package kr.ac.dankook.launch.common.security;

import jakarta.servlet.http.*;
import java.util.function.Supplier;
import org.springframework.security.web.csrf.*;
import org.springframework.util.StringUtils;

final class SpaCsrfTokenRequestHandler implements CsrfTokenRequestHandler {
  private final CsrfTokenRequestHandler plain = new CsrfTokenRequestAttributeHandler();
  private final CsrfTokenRequestHandler xor = new XorCsrfTokenRequestAttributeHandler();

  @Override
  public void handle(HttpServletRequest req, HttpServletResponse res, Supplier<CsrfToken> token) {
    xor.handle(req, res, token);
    token.get(); // 매 요청 쿠키를 발급해 SPA 가 항상 토큰을 갖게 함
  }

  @Override
  public String resolveCsrfTokenValue(HttpServletRequest req, CsrfToken token) {
    String header = req.getHeader(token.getHeaderName());
    return (StringUtils.hasText(header) ? plain : xor).resolveCsrfTokenValue(req, token);
  }
}
