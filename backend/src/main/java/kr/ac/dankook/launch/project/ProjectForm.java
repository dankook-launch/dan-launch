package kr.ac.dankook.launch.project;

import jakarta.validation.constraints.*;
import java.time.*;

public record ProjectForm(
    @NotBlank @Size(max = 100) String name,
    @NotBlank @Size(max = 200) String tagline,
    @NotNull @Pattern(regexp = "DIGITAL|PERFORMANCE|PUBLICATION|EVENT") String category,
    @NotBlank @Size(max = 500) String imageUrl,
    @NotBlank @Size(max = 500) String videoUrl,
    @Size(max = 500) String demoUrl,
    @NotBlank String problemDescription,
    @NotBlank @Size(max = 20) String progressStage,
    @NotNull @Min(1) Long goalAmount,
    @NotNull OffsetDateTime startAt,
    @NotNull OffsetDateTime endAt,
    @NotNull LocalDate releaseDueDate,
    @NotNull @Pattern(regexp = "CUMULATIVE|SINGLE") String benefitPolicy) {}
