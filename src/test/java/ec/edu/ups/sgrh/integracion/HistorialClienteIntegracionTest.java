package ec.edu.ups.sgrh.integracion;

import com.jayway.jsonpath.JsonPath;
import ec.edu.ups.sgrh.model.EstadoReserva;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Historial del cliente (RF-07) contra PostgreSQL 16 real (Testcontainers). Los datos se insertan con SQL
 * para fijar estados y facturas.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@ExtendWith(OutputCaptureExtension.class)
class HistorialClienteIntegracionTest {

    private static final String CLIENTES = "/api/v1/clientes";
    private static final String ID_ADMIN = "00000000-0000-0000-0000-000000000001";
    private static final AtomicInteger SECUENCIA = new AtomicInteger();

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16");

    @DynamicPropertySource
    static void propiedades(DynamicPropertyRegistry registro) {
        registro.add("SPRING_DATASOURCE_URL", POSTGRES::getJdbcUrl);
        registro.add("SPRING_DATASOURCE_USERNAME", POSTGRES::getUsername);
        registro.add("SPRING_DATASOURCE_PASSWORD", POSTGRES::getPassword);
        registro.add("SGRH_JWT_SECRET", () -> "clave-de-integracion-de-al-menos-32-caracteres");
        registro.add("SGRH_ADMIN_CLAVE_HASH", () -> new BCryptPasswordEncoder().encode("AdminPrueba2026"));
    }

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private EntityManagerFactory entidades;

    private String cliente;
    private String otro;

    @BeforeEach
    void preparar() {
        jdbc.execute("TRUNCATE reserva, habitacion, tipo_habitacion, cliente, parametro_hotel CASCADE");
        insertar("INSERT INTO parametro_hotel (usuario_id, vigente_desde, nombre_hotel, ruc, porcentaje_iva, "
                + "hora_check_in, hora_check_out, horas_sin_penalidad, porcentaje_penalidad, max_consumidor_final) "
                + "VALUES ('" + ID_ADMIN + "', '2020-01-01Z', 'Hotel', '0190001237001', 15, '14:00', '12:00', 48, "
                + "50, 50) RETURNING id");
        cliente = cliente();
        otro = cliente();
        insertar("INSERT INTO tipo_habitacion (nombre, capacidad_maxima, descripcion) VALUES ('Doble', 2, 'x') "
                + "RETURNING id");
        for (String numero : List.of("101", "102")) {
            insertar("INSERT INTO habitacion (tipo_id, numero, piso, estado) SELECT id, '" + numero
                    + "', 1, 'DISPONIBLE' FROM tipo_habitacion RETURNING id");
        }
    }

    private String insertar(String sql) {
        return jdbc.queryForObject(sql, UUID.class).toString();
    }

    private String cliente() {
        return insertar("INSERT INTO cliente (tipo_identificacion, identificacion, nombres_razon_social, "
                + "nacionalidad, telefono, correo, direccion, consentimiento) VALUES ('PASAPORTE', 'HIS"
                + SECUENCIA.incrementAndGet() + "', 'Nombre Reservado', 'x', 'x', 'x@example.com', 'x', true) "
                + "RETURNING id");
    }

    /** Reserva de una noche en las habitaciones indicadas; inactiva, para poder repetir fechas. */
    private String reserva(String clienteId, String codigo, String llegada, EstadoReserva estado,
                           String... habitaciones) {
        String id = jdbc.queryForObject("INSERT INTO reserva (cliente_id, usuario_id, parametro_id, codigo, "
                + "fecha_llegada, fecha_salida, adultos, ninos, canal, estado, observaciones) SELECT ?::uuid, "
                + "?::uuid, id, ?, ?::date, ?::date + 1, 1, 0, 'MOSTRADOR', ?, 'Nota reservada' FROM parametro_hotel "
                + "RETURNING id", UUID.class, clienteId, ID_ADMIN, codigo, llegada, llegada, estado.name()).toString();
        for (String numero : habitaciones) {
            jdbc.update("INSERT INTO reserva_habitacion (reserva_id, habitacion_id, fecha_llegada, fecha_salida, "
                    + "activa) SELECT r.id, h.id, r.fecha_llegada, r.fecha_salida, false FROM reserva r, "
                    + "habitacion h WHERE r.id = ?::uuid AND h.numero = ?", id, numero);
        }
        return id;
    }

    /** {@code compradorId} nulo: consumidor final. */
    private void factura(String reservaId, String compradorId, String estado, String total) {
        jdbc.update("INSERT INTO factura (reserva_id, cliente_id, numero, fecha_emision, subtotal, iva, total, "
                + "estado, xml_firmado, numero_autorizacion) VALUES (?::uuid, ?::uuid, ?, now(), ?::numeric, 0, "
                + "?::numeric, ?, 'x', 'AUT')", reservaId, compradorId,
                "001-001-%09d".formatted(SECUENCIA.incrementAndGet()), total, total, estado);
    }

    private ResultActions pedir(String perfil, String ruta) throws Exception {
        return mvc.perform(get(CLIENTES + ruta).with(jwt().jwt(j -> j.subject(ID_ADMIN))
                .authorities(new SimpleGrantedAuthority("ROLE_" + perfil))));
    }

    private ResultActions historial(String clienteId, String parametros) throws Exception {
        return pedir("GERENTE", "/" + clienteId + "/historial" + parametros).andExpect(status().isOk())
                .andExpect(jsonPath("$.errors", hasSize(0))).andExpect(jsonPath("$.data", hasSize(1)));
    }

    @Test
    void incluyeTodosLosEstadosDeLaMasRecienteALaMasAntigua(CapturedOutput salida) throws Exception {
        // Se insertan desordenadas: el orden no puede venir de la inserción.
        reserva(cliente, "R-MAR", "2026-03-10", EstadoReserva.CANCELADA, "101");
        reserva(cliente, "R-JUN", "2026-06-10", EstadoReserva.PENDIENTE, "102", "101");
        reserva(cliente, "R-ENE", "2026-01-10", EstadoReserva.FINALIZADA, "101");
        reserva(cliente, "R-MAY", "2026-05-10", EstadoReserva.CONFIRMADA, "101");
        reserva(cliente, "R-FEB", "2026-02-10", EstadoReserva.NO_SHOW, "102");
        reserva(cliente, "R-ABR", "2026-04-10", EstadoReserva.EN_CURSO, "101");
        reserva(otro, "R-OTRO", "2026-07-10", EstadoReserva.NO_SHOW, "101");

        // El orden pedido por parámetro se ignora.
        historial(cliente, "?sort=codigo,asc")
                .andExpect(jsonPath("$.data[0].reservas[*].codigo",
                        contains("R-JUN", "R-MAY", "R-ABR", "R-MAR", "R-FEB", "R-ENE")))
                .andExpect(jsonPath("$.data[0].reservas[*].estado", contains("PENDIENTE", "CONFIRMADA", "EN_CURSO",
                        "CANCELADA", "NO_SHOW", "FINALIZADA")))
                .andExpect(jsonPath("$.data[0].reservas[0].habitaciones", contains("101", "102")))
                .andExpect(jsonPath("$.data[0].reservas[4].habitaciones", contains("102")))
                .andExpect(jsonPath("$.data[0].reservas[0].fechaLlegada").value("2026-06-10"))
                .andExpect(jsonPath("$.data[0].reservas[0].fechaSalida").value("2026-06-11"))
                .andExpect(jsonPath("$.data[0].totalReservas").value(6))
                .andExpect(jsonPath("$.data[0].totalNoShow").value(1));
        assertFalse(salida.getAll().toLowerCase().contains("reservad"));
    }

    @Test
    void soloSumaLaFacturaAutorizadaAunqueSeaDeOtroComprador() throws Exception {
        List<String> estados = List.of("AUTORIZADA", "PENDIENTE_ENVIO", "RECHAZADA", "GENERADA", "ERROR_ENVIO",
                "ANULADA");
        for (int i = 0; i < estados.size(); i++) {
            factura(reserva(cliente, "F" + i, "2026-06-2" + (9 - i), EstadoReserva.FINALIZADA, "101"), cliente,
                    estados.get(i), "100.10");
        }
        factura(reserva(cliente, "F6", "2026-06-10", EstadoReserva.FINALIZADA, "101"), otro, "AUTORIZADA", "20.20");
        String refacturada = reserva(cliente, "F7", "2026-06-09", EstadoReserva.FINALIZADA, "101", "102");
        factura(refacturada, cliente, "RECHAZADA", "500");
        factura(refacturada, null, "AUTORIZADA", "3.03");
        // La paga este cliente, pero la reserva es de otro.
        factura(reserva(otro, "AJENA", "2026-06-08", EstadoReserva.FINALIZADA, "101"), cliente, "AUTORIZADA", "900");

        historial(cliente, "")
                .andExpect(jsonPath("$.data[0].reservas[*].valorFacturado",
                        contains(100.10, 0.0, 0.0, 0.0, 0.0, 0.0, 20.20, 3.03)))
                .andExpect(jsonPath("$.data[0].totalReservas").value(8))
                .andExpect(jsonPath("$.data[0].totalFacturado").value(123.33));
    }

    /** Siete reservas en páginas de tres, dos de ellas con la misma llegada. */
    @Test
    void losTotalesSonLosMismosEnTodasLasPaginas() throws Exception {
        for (int i = 0; i < 7; i++) {
            String id = reserva(cliente, "P" + i, LocalDate.of(2026, 5, 1).plusDays(i / 2).toString(),
                    i % 3 == 0 ? EstadoReserva.NO_SHOW : EstadoReserva.FINALIZADA, "101");
            if (i % 3 != 0) {
                factura(id, cliente, "AUTORIZADA", "10.25");
            }
        }
        List<String> codigos = new ArrayList<>();
        int[] tamanos = {3, 3, 1, 0};
        for (int pagina = 0; pagina < tamanos.length; pagina++) {
            String json = historial(cliente, "?size=3&page=" + pagina)
                    .andExpect(jsonPath("$.data[0].reservas", hasSize(tamanos[pagina])))
                    .andExpect(jsonPath("$.data[0].totalReservas").value(7))
                    .andExpect(jsonPath("$.data[0].totalNoShow").value(3))
                    .andExpect(jsonPath("$.data[0].totalFacturado").value(41.00))
                    .andReturn().getResponse().getContentAsString();
            codigos.addAll(JsonPath.<List<String>>read(json, "$.data[0].reservas[*].codigo"));
        }
        assertEquals("P6", codigos.getFirst());
        assertEquals(7, codigos.stream().distinct().count(), "ninguna se repite ni se pierde entre páginas");
    }

    @Test
    void clienteSinReservasOInexistente() throws Exception {
        String json = historial(cliente, "").andExpect(jsonPath("$.data[0].reservas", hasSize(0)))
                .andExpect(jsonPath("$.data[0].totalReservas").value(0))
                .andExpect(jsonPath("$.data[0].totalNoShow").value(0))
                .andReturn().getResponse().getContentAsString();
        assertEquals("0.0", JsonPath.read(json, "$.data[0].totalFacturado").toString());
        pedir("GERENTE", "/" + UUID.randomUUID() + "/historial").andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errors[0].mensaje").value("El cliente no existe"));
        pedir("GERENTE", "/no-es-un-id/historial").andExpect(status().isBadRequest());
    }

    /** Cliente, página, habitaciones y totales: cuatro consultas, sin importar cuántas reservas haya. */
    @Test
    void elNumeroDeConsultasNoDependeDeLasReservas() throws Exception {
        Statistics estadisticas = entidades.unwrap(SessionFactory.class).getStatistics();
        estadisticas.setStatisticsEnabled(true);
        try {
            for (int cuantas : new int[]{1, 15}) {
                for (int i = 0; i < cuantas; i++) {
                    factura(reserva(cliente, "N" + cuantas + "-" + i, "2026-05-01", EstadoReserva.FINALIZADA, "101",
                            "102"), cliente, "AUTORIZADA", "10");
                }
                estadisticas.clear();
                historial(cliente, "");
                assertEquals(4, estadisticas.getPrepareStatementCount());
            }
        } finally {
            estadisticas.setStatisticsEnabled(false);
        }
    }

    /** El Gerente solo entra al historial; en las demás rutas de clientes sigue recibiendo 403. */
    @ParameterizedTest
    @CsvSource({
            "ADMINISTRADOR, 200, 200",
            "RECEPCIONISTA, 200, 200",
            "GERENTE,       200, 403",
            "CONTADOR,      403, 403",
            "AMA_DE_LLAVES, 403, 403"
    })
    void permisosPorPerfil(String perfil, int historial, int resto) throws Exception {
        verificar(perfil, "/" + cliente + "/historial", historial);
        for (String ruta : List.of("", "/" + cliente, "/" + cliente + "/solicitudes-datos")) {
            verificar(perfil, ruta, resto);
        }
        mvc.perform(get(CLIENTES + "/" + cliente + "/historial")).andExpect(status().isUnauthorized());
    }

    private void verificar(String perfil, String ruta, int estado) throws Exception {
        ResultActions r = pedir(perfil, ruta).andExpect(status().is(estado));
        if (estado == 403) {
            r.andExpect(jsonPath("$.errors[0].mensaje").value("Acceso no autorizado"));
        }
    }

    @Test
    void swaggerDocumentaElHistorial() throws Exception {
        mvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['" + CLIENTES + "/{id}/historial'].get.responses['404']").exists());
    }
}
