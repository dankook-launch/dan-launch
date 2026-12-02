package kr.ac.dankook.launch.common.error;

import org.springframework.http.HttpStatus;

public interface ErrorCode {
  String name();

  HttpStatus status();

  String message();
}
