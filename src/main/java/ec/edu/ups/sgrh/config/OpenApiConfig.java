package ec.edu.ups.sgrh.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Documentación OpenAPI del SGRH. Swagger UI en {@code /swagger-ui.html}.
 * Declara el esquema Bearer (JWT, P-01) para probar los endpoints protegidos.
 */
@Configuration
public class OpenApiConfig {

    static final String ESQUEMA_SEGURIDAD = "bearerAuth";

    @Bean
    public OpenAPI sgrhOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("API SGRH")
                        .version("v1")
                        .description("API REST del Sistema de Gestión de Reservas de Hoteles. "
                                + "Todas las respuestas usan el envoltorio ResponseRest (data y errors)."))
                .components(new Components()
                        .addSecuritySchemes(ESQUEMA_SEGURIDAD, new SecurityScheme()
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT")
                                .description("En cada petición se comprueba que el usuario sigue activo (si no, "
                                        + "401) y se aplica su perfil actual.")))
                .addSecurityItem(new SecurityRequirement().addList(ESQUEMA_SEGURIDAD));
    }
}
