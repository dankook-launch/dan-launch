package kr.ac.dankook.launch.settle.reward;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** D.3.5: deterministic simulation only. Never connects to SMTP or sends external messages. */
@Component
public class MockMailSender {
    public enum Result { SUCCESS, FAILED }
    private final String failMarker;
    public MockMailSender(@Value("${app.mail.mock-fail-marker:+fail}") String failMarker) {
        this.failMarker = failMarker;
    }
    public Result send(String to, String subject, String body, int attemptNo) {
        return attemptNo == 1 && !failMarker.isEmpty() && to.contains(failMarker) ? Result.FAILED : Result.SUCCESS;
    }
}
