package kr.ac.dankook.launch.support;

import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.beans.factory.support.BeanDefinitionRegistry;
import org.springframework.beans.factory.support.BeanDefinitionRegistryPostProcessor;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

/** Explicit outage scenario only; normal integration tests retain the real A bean. */
@TestConfiguration
public class WithoutTeamAuthorization {
  @Bean
  static BeanDefinitionRegistryPostProcessor removeAForOutageScenario() {
    return new BeanDefinitionRegistryPostProcessor() {
      public void postProcessBeanDefinitionRegistry(BeanDefinitionRegistry registry) {
        for (String name : registry.getBeanDefinitionNames()) {
          String type = registry.getBeanDefinition(name).getBeanClassName();
          if (type != null && type.startsWith("kr.ac.dankook.launch.project."))
            registry.removeBeanDefinition(name);
        }
        if (registry.containsBeanDefinition("teamAuthorizationService"))
          registry.removeBeanDefinition("teamAuthorizationService");
        if (registry.containsBeanDefinition("teamService"))
          registry.removeBeanDefinition("teamService");
        if (registry.containsBeanDefinition("teamController"))
          registry.removeBeanDefinition("teamController");
      }

      public void postProcessBeanFactory(ConfigurableListableBeanFactory factory) {}
    };
  }
}
