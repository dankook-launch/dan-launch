package kr.ac.dankook.launch.common.error;

import java.util.Map;

public record ApiError(
    String code, String message, Map<String, Object> details, Map<String, String> fieldErrors) {}
