package ec.edu.ups.sgrh.controller;

import ec.edu.ups.sgrh.request.AgrupacionOcupacion;
import ec.edu.ups.sgrh.request.FormatoExportacion;
import ec.edu.ups.sgrh.response.LibroDiarioResponseRest;
import ec.edu.ups.sgrh.response.OcupacionResponseRest;
import ec.edu.ups.sgrh.response.RegistroHuespedesResponseRest;
import ec.edu.ups.sgrh.response.ResponseRest;
import ec.edu.ups.sgrh.service.ExportacionReporteService;
import ec.edu.ups.sgrh.service.ReporteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.Locale;

@RestController
@RequestMapping("/api/v1/reportes")
@Tag(name = "Reportes", description = "Libro diario, registro de huéspedes y ocupación (RF-26, RF-27, RF-28), "
        + "y su exportación a PDF y Excel (RF-29). "
        + "Sin paginación: los totales son los de todo el rango")
@ApiResponses({
        @ApiResponse(responseCode = "401", description = "Acceso no autorizado: sin token o token inválido",
                content = @Content(schema = @Schema(implementation = ResponseRest.class))),
        @ApiResponse(responseCode = "403", description = "Acceso no autorizado: el perfil no tiene permiso",
                content = @Content(schema = @Schema(implementation = ResponseRest.class))),
        @ApiResponse(responseCode = "500", description = "Error interno",
                content = @Content(schema = @Schema(implementation = ResponseRest.class)))
})
public class ReporteRestController {

    private static final String XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";

    private final ReporteService reporteService;
    private final ExportacionReporteService exportacionService;

    public ReporteRestController(ReporteService reporteService, ExportacionReporteService exportacionService) {
        this.reporteService = reporteService;
        this.exportacionService = exportacionService;
    }

    @GetMapping("/libro-diario")
    @PreAuthorize("hasAnyRole('ADMINISTRADOR', 'GERENTE', 'CONTADOR')")
    @Operation(summary = "Libro diario",
            description = "Administrador, Gerente y Contador. Líneas de los asientos del rango, por fecha, "
                    + "número de asiento y orden de línea, con los totales de debe y haber.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Libro diario, en un solo elemento de data",
                    content = @Content(schema = @Schema(implementation = LibroDiarioResponseRest.class))),
            @ApiResponse(responseCode = "400", description = "Falta un parámetro o tiene un formato inválido",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "422",
                    description = "hasta es anterior a desde o el rango supera 366 días",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class)))
    })
    public ResponseEntity<LibroDiarioResponseRest> libroDiario(
            @Parameter(description = "Primer día del rango", example = "2026-12-01")
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @Parameter(description = "Último día del rango", example = "2026-12-28")
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta) {
        return ResponseEntity.ok(RespuestasRest.con(LibroDiarioResponseRest::new,
                reporteService.libroDiario(desde, hasta)));
    }

    @GetMapping("/huespedes")
    @PreAuthorize("hasAnyRole('ADMINISTRADOR', 'GERENTE')")
    @Operation(summary = "Registro de huéspedes",
            description = "Administrador y Gerente. Todos los huéspedes con check-in en el rango, según la fecha "
                    + "del hotel (America/Guayaquil). La salida es nula mientras siguen alojados; salidaPrevista es "
                    + "la fecha de salida de la reserva.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Registro de huéspedes, en un solo elemento de data",
                    content = @Content(schema = @Schema(implementation = RegistroHuespedesResponseRest.class))),
            @ApiResponse(responseCode = "400", description = "Falta un parámetro o tiene un formato inválido",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "422",
                    description = "hasta es anterior a desde o el rango supera 366 días",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class)))
    })
    public ResponseEntity<RegistroHuespedesResponseRest> registroHuespedes(
            @Parameter(description = "Primer día del rango", example = "2026-12-01")
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @Parameter(description = "Último día del rango", example = "2026-12-28")
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta) {
        return ResponseEntity.ok(RespuestasRest.con(RegistroHuespedesResponseRest::new,
                reporteService.registroHuespedes(desde, hasta)));
    }

    @GetMapping("/ocupacion")
    @PreAuthorize("hasAnyRole('ADMINISTRADOR', 'GERENTE')")
    @Operation(summary = "Registro de ocupación",
            description = "Administrador y Gerente. Noches de reservas EN_CURSO o FINALIZADA (en estas, solo las "
                    + "anteriores a la fecha del check-out, también para los importes) frente al total "
                    + "actual de habitaciones por cada día; las que están en mantenimiento no se descuentan. Incluye "
                    + "una fila por periodo, también sin ocupación, y los totales calculados sobre las sumas. "
                    + "Importes sin IVA.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Registro de ocupación, en un solo elemento de data",
                    content = @Content(schema = @Schema(implementation = OcupacionResponseRest.class))),
            @ApiResponse(responseCode = "400", description = "Falta un parámetro o tiene un formato inválido",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "422",
                    description = "hasta es anterior a desde, hasta es posterior a hoy o el rango supera 366 días",
                    content = @Content(schema = @Schema(implementation = ResponseRest.class)))
    })
    public ResponseEntity<OcupacionResponseRest> ocupacion(
            @Parameter(description = "Primer día del rango", example = "2026-12-01")
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @Parameter(description = "Último día del rango", example = "2026-12-28")
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta,
            @Parameter(description = "Una fila por día o por mes") @RequestParam AgrupacionOcupacion agrupacion) {
        return ResponseEntity.ok(RespuestasRest.con(OcupacionResponseRest::new,
                reporteService.ocupacion(desde, hasta, agrupacion)));
    }

    @GetMapping("/libro-diario/exportacion")
    @PreAuthorize("hasAnyRole('ADMINISTRADOR', 'GERENTE', 'CONTADOR')")
    @Operation(summary = "Exportar libro diario",
            description = "Administrador, Gerente y Contador. Descarga en PDF o Excel las mismas filas y totales de la consulta. Los "
                    + "errores se responden en JSON.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Archivo del reporte",
                    content = {
                            @Content(mediaType = MediaType.APPLICATION_PDF_VALUE,
                                    schema = @Schema(type = "string", format = "binary")),
                            @Content(mediaType = XLSX, schema = @Schema(type = "string", format = "binary"))}),
            @ApiResponse(responseCode = "400", description = "Falta un parámetro o tiene un formato inválido",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "422", description = "hasta es anterior a desde, el rango supera 366 días "
                    + "o no hay parámetros del hotel",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ResponseRest.class)))
    })
    public ResponseEntity<byte[]> exportarLibroDiario(
            @Parameter(description = "Primer día del rango", example = "2026-12-01")
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @Parameter(description = "Último día del rango", example = "2026-12-28")
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta,
            @Parameter(description = "Formato del archivo") @RequestParam FormatoExportacion formato) {
        return archivo("libro-diario", desde, hasta, formato,
                exportacionService.libroDiario(desde, hasta, formato));
    }

    @GetMapping("/huespedes/exportacion")
    @PreAuthorize("hasAnyRole('ADMINISTRADOR', 'GERENTE')")
    @Operation(summary = "Exportar registro de huéspedes",
            description = "Administrador y Gerente. Descarga en PDF o Excel las mismas filas y totales de la consulta. Los "
                    + "errores se responden en JSON.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Archivo del reporte",
                    content = {
                            @Content(mediaType = MediaType.APPLICATION_PDF_VALUE,
                                    schema = @Schema(type = "string", format = "binary")),
                            @Content(mediaType = XLSX, schema = @Schema(type = "string", format = "binary"))}),
            @ApiResponse(responseCode = "400", description = "Falta un parámetro o tiene un formato inválido",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "422", description = "hasta es anterior a desde, el rango supera 366 días "
                    + "o no hay parámetros del hotel",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ResponseRest.class)))
    })
    public ResponseEntity<byte[]> exportarHuespedes(
            @Parameter(description = "Primer día del rango", example = "2026-12-01")
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @Parameter(description = "Último día del rango", example = "2026-12-28")
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta,
            @Parameter(description = "Formato del archivo") @RequestParam FormatoExportacion formato) {
        return archivo("huespedes", desde, hasta, formato,
                exportacionService.registroHuespedes(desde, hasta, formato));
    }

    @GetMapping("/ocupacion/exportacion")
    @PreAuthorize("hasAnyRole('ADMINISTRADOR', 'GERENTE')")
    @Operation(summary = "Exportar registro de ocupación",
            description = "Administrador y Gerente. Descarga en PDF o Excel las mismas filas y totales de la consulta. Los "
                    + "errores se responden en JSON.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Archivo del reporte",
                    content = {
                            @Content(mediaType = MediaType.APPLICATION_PDF_VALUE,
                                    schema = @Schema(type = "string", format = "binary")),
                            @Content(mediaType = XLSX, schema = @Schema(type = "string", format = "binary"))}),
            @ApiResponse(responseCode = "400", description = "Falta un parámetro o tiene un formato inválido",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ResponseRest.class))),
            @ApiResponse(responseCode = "422", description = "hasta es anterior a desde, hasta es posterior a hoy, el rango supera 366 días "
                    + "o no hay parámetros del hotel",
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ResponseRest.class)))
    })
    public ResponseEntity<byte[]> exportarOcupacion(
            @Parameter(description = "Primer día del rango", example = "2026-12-01")
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @Parameter(description = "Último día del rango", example = "2026-12-28")
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta,
            @Parameter(description = "Una fila por día o por mes") @RequestParam AgrupacionOcupacion agrupacion,
            @Parameter(description = "Formato del archivo") @RequestParam FormatoExportacion formato) {
        return archivo("ocupacion", desde, hasta, formato,
                exportacionService.ocupacion(desde, hasta, agrupacion, formato));
    }

    /** Excepción al contrato de respuesta: el archivo va sin {@code ResponseRest}. El formato manda sobre Accept. */
    private static ResponseEntity<byte[]> archivo(String reporte, LocalDate desde, LocalDate hasta,
                                                  FormatoExportacion formato, byte[] contenido) {
        String nombre = reporte + "_" + desde + "_" + hasta + "." + formato.name().toLowerCase(Locale.ROOT);
        return ResponseEntity.ok()
                .contentType(formato == FormatoExportacion.PDF ? MediaType.APPLICATION_PDF
                        : MediaType.parseMediaType(XLSX))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(nombre).build().toString())
                .body(contenido);
    }
}
