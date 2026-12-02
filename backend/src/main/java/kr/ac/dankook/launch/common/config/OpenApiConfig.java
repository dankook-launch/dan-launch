package kr.ac.dankook.launch.common.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.*;

@Configuration
public class OpenApiConfig {
  @Bean
  OpenAPI launchApi() {
    return new OpenAPI().info(new Info().title("단국 Launch API").version("v1"));
  }
}
