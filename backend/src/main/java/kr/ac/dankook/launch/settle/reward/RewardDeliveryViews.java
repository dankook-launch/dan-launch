package kr.ac.dankook.launch.settle.reward;

import jakarta.validation.constraints.*;
import java.time.OffsetDateTime;
import java.util.List;

public final class RewardDeliveryViews {
    private RewardDeliveryViews() {}
    public enum Method { EMAIL, DIRECT }
    public record Create(@Positive long pledgeId, @Positive long minAmount, @NotNull Method method,
                         @Size(max=500) String codeUrl, @Size(max=500) String memo) {}
    public record Edit(@Size(max=500) String codeUrl, @Size(max=500) String memo, @NotNull Boolean resend) {}
    public record BulkDirect(@Positive long minAmount, @NotEmpty List<@NotNull @Positive Long> pledgeIds) {}
    public record BulkDirectResult(int done, int skipped) {}
    public record Row(long pledgeId, String name, String email, long amount, OffsetDateTime pledgedAt,
                      long minAmount, Long deliveryId, String method, String deliveryStatus, String codeUrl,
                      String memo, OffsetDateTime deliveredAt, long attempts) {}
}
