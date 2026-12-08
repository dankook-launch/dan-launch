package kr.ac.dankook.launch.project;

import java.util.*;

public final class ProjectEditPolicy {
  private ProjectEditPolicy() {}

  public static final List<String> ALL =
      List.of(
          "name",
          "tagline",
          "category",
          "imageUrl",
          "videoUrl",
          "demoUrl",
          "problemDescription",
          "progressStage",
          "goalAmount",
          "startAt",
          "endAt",
          "releaseDueDate",
          "benefitPolicy");

  public static List<String> editableFields(String status) {
    return switch (status) {
      case "DRAFT" -> ALL;
      case "APPROVED" ->
          List.of(
              "name",
              "tagline",
              "category",
              "imageUrl",
              "videoUrl",
              "demoUrl",
              "problemDescription",
              "progressStage",
              "startAt",
              "endAt",
              "releaseDueDate");
      case "ONGOING" ->
          List.of(
              "tagline", "imageUrl", "videoUrl", "demoUrl", "problemDescription", "progressStage");
      case "SUCCEEDED" -> List.of("releaseDueDate");
      default -> List.of();
    };
  }

  public static Map<String, Object> values(ProjectForm f) {
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("name", f.name());
    m.put("tagline", f.tagline());
    m.put("category", f.category());
    m.put("imageUrl", f.imageUrl());
    m.put("videoUrl", f.videoUrl());
    m.put("demoUrl", f.demoUrl());
    m.put("problemDescription", f.problemDescription());
    m.put("progressStage", f.progressStage());
    m.put("goalAmount", f.goalAmount());
    m.put("startAt", f.startAt().toInstant());
    m.put("endAt", f.endAt().toInstant());
    m.put("releaseDueDate", f.releaseDueDate());
    m.put("benefitPolicy", f.benefitPolicy());
    return m;
  }

  public static List<String> changed(ProjectForm before, ProjectForm after) {
    var a = values(before);
    var b = values(after);
    return ALL.stream().filter(k -> !Objects.equals(a.get(k), b.get(k))).toList();
  }
}
