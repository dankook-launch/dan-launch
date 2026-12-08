package kr.ac.dankook.launch.project;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "app.scheduler.enabled", havingValue = "true", matchIfMissing = true)
public class ProjectStartScheduler {
  private final ProjectStartService service;

  public ProjectStartScheduler(ProjectStartService service) {
    this.service = service;
  }

  @Scheduled(fixedDelayString = "${app.scheduler.delay-ms}")
  public void tick() {
    service.startDueProjects();
  }
}
