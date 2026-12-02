package kr.ac.dankook.launch.common.web;

import kr.ac.dankook.launch.common.error.*;

public final class RequestKeys {
  private RequestKeys() {}

  public static final String HEADER = "Idempotency-Key";

  public static String require(String value) {
    if (value == null || !value.matches("[A-Za-z0-9-]{1,64}"))
      throw new BusinessException(CommonErrorCode.INVALID_INPUT);
    return value;
  }
}
