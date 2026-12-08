package kr.ac.dankook.launch.common.error;

import java.util.Map;

public class InputValidationException extends BusinessException {
  private final Map<String, String> fields;

  public InputValidationException(ErrorCode code, Map<String, String> fields) {
    super(code);
    this.fields = Map.copyOf(fields);
  }

  public Map<String, String> fields() {
    return fields;
  }
}
