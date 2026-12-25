package edu.bsu.campus;

import io.swagger.v3.oas.models.*;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.*;
import java.util.*;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.*;

@Configuration
public class OpenApiConfig {
  @Bean
  OpenAPI openAPI() {
    return new OpenAPI()
        .info(
            new Info()
                .title("Campus Information System Backend")
                .version("1.0.0")
                .description(
                    "Zhang KaiLin backend. Cookie sessions, CSRF-protected writes, role and object authorization. Login consumes URL-encoded form data. GET /api/v1/auth/csrf before login and again after login. First login requires a password change. Structured personal data uses application-layer dynamic masking: DEFAULT applies viewer/subject/business-scope rules; FULL is an audited ADMIN/REGISTRAR override requiring a purpose code. dataVisibility identifies FULL or MASKED responses. This is not SQL Server native database masking."))
        .components(
            new Components()
                .addSecuritySchemes(
                    "session",
                    new SecurityScheme()
                        .type(SecurityScheme.Type.APIKEY)
                        .in(SecurityScheme.In.COOKIE)
                        .name("CAMPUSSESSION"))
                .addSecuritySchemes(
                    "csrf",
                    new SecurityScheme()
                        .type(SecurityScheme.Type.APIKEY)
                        .in(SecurityScheme.In.HEADER)
                        .name("X-CSRF-TOKEN")));
  }

  @Bean
  OpenApiCustomizer contracts() {
    return api ->
        api.getPaths()
            .forEach(
                (path, item) ->
                    item.readOperationsMap()
                        .forEach(
                            (method, op) -> {
                              boolean publicPath =
                                  Set.of(
                                          "/health",
                                          "/api/v1/auth/csrf",
                                          "/api/v1/auth/login",
                                          "/api/v1/privacy-notice")
                                      .contains(path);
                              boolean write =
                                  Set.of(
                                          PathItem.HttpMethod.POST,
                                          PathItem.HttpMethod.PUT,
                                          PathItem.HttpMethod.PATCH,
                                          PathItem.HttpMethod.DELETE)
                                      .contains(method);
                              var security = new SecurityRequirement();
                              if (!publicPath) security.addList("session");
                              if (write) security.addList("csrf");
                              op.setSecurity(security.isEmpty() ? List.of() : List.of(security));
                            }));
  }
}
