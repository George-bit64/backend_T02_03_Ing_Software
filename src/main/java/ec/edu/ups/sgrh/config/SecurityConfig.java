package ec.edu.ups.sgrh.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Seguridad de la API: sin estado, sin sesión ni formulario, con token JWT Bearer (P-01, A-03).
 * Solo son públicos el login y la documentación OpenAPI; todo lo demás exige autenticación.
 * Los permisos por perfil (SRS 2.7, RF-02) se verifican aquí por ruta y también con
 * {@code @PreAuthorize} en cada controller.
 */
@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

    /*
     * /error no es pública (decisión aceptada). Efecto conocido: un sendError producido fuera
     * del controller (p. ej., el firewall de Spring Security ante una URL con // o %2e) pasa por
     * el despacho ERROR y se responde con 401 "Acceso no autorizado" en lugar del código real.
     */
    static final String[] RUTAS_PUBLICAS = {
            "/api/v1/auth/login",
            "/swagger-ui.html",
            "/swagger-ui/**",
            "/v3/api-docs/**"
    };

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http,
                                                   RestAuthenticationEntryPoint authenticationEntryPoint,
                                                   RestAccessDeniedHandler accessDeniedHandler,
                                                   JwtAuthenticationConverter jwtAuthenticationConverter)
            throws Exception {
        http
                .csrf(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(RUTAS_PUBLICAS).permitAll()
                        // Gestión de usuarios y parámetros: solo Administrador (SRS 2.7, RF-01, RF-04).
                        .requestMatchers("/api/v1/usuarios", "/api/v1/usuarios/**").hasRole("ADMINISTRADOR")
                        .requestMatchers("/api/v1/parametros", "/api/v1/parametros/**").hasRole("ADMINISTRADOR")
                        // Plan de cuentas y reglas contables: Administrador y Contador (SRS 2.7, RF-03).
                        .requestMatchers("/api/v1/cuentas-contables", "/api/v1/cuentas-contables/**",
                                "/api/v1/reglas-contables", "/api/v1/reglas-contables/**")
                        .hasAnyRole("ADMINISTRADOR", "CONTADOR")
                        // Historial del cliente (RF-07): única ruta de clientes para el Gerente.
                        .requestMatchers(HttpMethod.GET, "/api/v1/clientes/*/historial")
                        .hasAnyRole("ADMINISTRADOR", "GERENTE", "RECEPCIONISTA")
                        // Clientes y solicitudes de datos: Administrador y Recepcionista (SRS 2.7, RF-05, RF-08).
                        .requestMatchers("/api/v1/clientes", "/api/v1/clientes/**")
                        .hasAnyRole("ADMINISTRADOR", "RECEPCIONISTA")
                        // Habitaciones, tipos y tarifas (RF-09): consulta por perfil; el resto, solo Administrador.
                        .requestMatchers(HttpMethod.GET, "/api/v1/habitaciones", "/api/v1/habitaciones/**")
                        .hasAnyRole("ADMINISTRADOR", "RECEPCIONISTA", "AMA_DE_LLAVES")
                        .requestMatchers(HttpMethod.GET, "/api/v1/tipos-habitacion", "/api/v1/tipos-habitacion/**",
                                "/api/v1/tarifas", "/api/v1/tarifas/**")
                        .hasAnyRole("ADMINISTRADOR", "RECEPCIONISTA")
                        .requestMatchers(HttpMethod.PATCH, "/api/v1/habitaciones/*/limpieza")
                        .hasAnyRole("ADMINISTRADOR", "AMA_DE_LLAVES")
                        .requestMatchers("/api/v1/habitaciones", "/api/v1/habitaciones/**",
                                "/api/v1/tipos-habitacion", "/api/v1/tipos-habitacion/**",
                                "/api/v1/tarifas", "/api/v1/tarifas/**")
                        .hasRole("ADMINISTRADOR")
                        // Correos de confirmación (RF-13): el Contador no los consulta, aunque sí las reservas.
                        .requestMatchers("/api/v1/reservas/*/notificaciones",
                                "/api/v1/notificaciones", "/api/v1/notificaciones/**")
                        .hasAnyRole("ADMINISTRADOR", "RECEPCIONISTA")
                        // Disponibilidad, reservas, pagos y facturas (RF-10, RF-11, RF-19, RF-21): el Contador solo consulta.
                        .requestMatchers(HttpMethod.GET, "/api/v1/reservas", "/api/v1/reservas/**")
                        .hasAnyRole("ADMINISTRADOR", "RECEPCIONISTA", "CONTADOR")
                        // El Gerente no consulta reservas, pero sí cancela y cierra la salida (RF-15, RF-18).
                        .requestMatchers(HttpMethod.POST, "/api/v1/reservas/*/cancelacion",
                                "/api/v1/reservas/*/check-out")
                        .hasAnyRole("ADMINISTRADOR", "GERENTE", "RECEPCIONISTA")
                        .requestMatchers("/api/v1/reservas", "/api/v1/reservas/**",
                                "/api/v1/disponibilidad", "/api/v1/disponibilidad/**")
                        .hasAnyRole("ADMINISTRADOR", "RECEPCIONISTA")
                        // Notas de crédito (RF-22): el Recepcionista solo las consulta.
                        .requestMatchers(HttpMethod.POST, "/api/v1/facturas/*/nota-credito",
                                "/api/v1/facturas/*/nota-credito/**")
                        .hasAnyRole("ADMINISTRADOR", "CONTADOR")
                        // Facturas (RF-19): emitir va por /reservas; aquí se consultan y reenvían.
                        .requestMatchers("/api/v1/facturas", "/api/v1/facturas/**")
                        .hasAnyRole("ADMINISTRADOR", "RECEPCIONISTA", "CONTADOR")
                        // Gastos (RF-24).
                        .requestMatchers("/api/v1/gastos", "/api/v1/gastos/**")
                        .hasAnyRole("ADMINISTRADOR", "GERENTE", "CONTADOR")
                        // Reportes y su exportación (RF-26 a RF-29): el Contador solo ve el libro diario.
                        .requestMatchers("/api/v1/reportes/libro-diario", "/api/v1/reportes/libro-diario/exportacion")
                        .hasAnyRole("ADMINISTRADOR", "GERENTE", "CONTADOR")
                        .requestMatchers("/api/v1/reportes", "/api/v1/reportes/**")
                        .hasAnyRole("ADMINISTRADOR", "GERENTE")
                        .anyRequest().authenticated())
                .oauth2ResourceServer(rs -> rs
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter))
                        .authenticationEntryPoint(authenticationEntryPoint)
                        .accessDeniedHandler(accessDeniedHandler))
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint(authenticationEntryPoint)
                        .accessDeniedHandler(accessDeniedHandler));
        return http.build();
    }

    /** Hash de contraseñas con BCrypt (RNF-04). */
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
