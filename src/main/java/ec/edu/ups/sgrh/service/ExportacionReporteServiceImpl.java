package ec.edu.ups.sgrh.service;

import ec.edu.ups.sgrh.exception.ReglaNegocioException;
import ec.edu.ups.sgrh.model.ParametroHotel;
import ec.edu.ups.sgrh.model.TipoIdentificacion;
import ec.edu.ups.sgrh.repository.ParametroHotelRepository;
import ec.edu.ups.sgrh.request.AgrupacionOcupacion;
import ec.edu.ups.sgrh.request.FormatoExportacion;
import ec.edu.ups.sgrh.response.HuespedRegistradoResponse;
import ec.edu.ups.sgrh.response.LibroDiarioResponse;
import ec.edu.ups.sgrh.response.LineaDiarioResponse;
import ec.edu.ups.sgrh.response.OcupacionPeriodoResponse;
import ec.edu.ups.sgrh.response.OcupacionResponse;
import ec.edu.ups.sgrh.response.RegistroHuespedesResponse;
import ec.edu.ups.sgrh.service.TablaReporte.Columna;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.util.Arrays;
import java.util.List;

import static ec.edu.ups.sgrh.config.ClockConfig.ZONA_HOTEL;

/**
 * Sin transacción propia: los datos ya están leídos cuando empieza a generarse el archivo.
 */
@Service
public class ExportacionReporteServiceImpl implements ExportacionReporteService {

    private static final String TOTAL = "Total";

    private final ReporteService reporteService;
    private final ParametroHotelRepository parametroHotelRepository;
    private final Clock clock;

    public ExportacionReporteServiceImpl(ReporteService reporteService,
                                         ParametroHotelRepository parametroHotelRepository, Clock clock) {
        this.reporteService = reporteService;
        this.parametroHotelRepository = parametroHotelRepository;
        this.clock = clock;
    }

    @Override
    public byte[] libroDiario(LocalDate desde, LocalDate hasta, FormatoExportacion formato) {
        LibroDiarioResponse r = reporteService.libroDiario(desde, hasta);
        return generar(formato, new TablaReporte("Libro diario", nombreHotel(), r.desde(), r.hasta(),
                List.of(new Columna("Fecha", 12), new Columna("N.º de asiento", 11), new Columna("Cuenta", 13),
                        new Columna("Nombre de la cuenta", 28), new Columna("Detalle", 44),
                        new Columna("Debe (USD)", 14), new Columna("Haber (USD)", 14)),
                r.lineas().stream().map(ExportacionReporteServiceImpl::fila).toList(),
                Arrays.asList(TOTAL, null, null, null, null, r.totalDebe(), r.totalHaber())));
    }

    @Override
    public byte[] registroHuespedes(LocalDate desde, LocalDate hasta, FormatoExportacion formato) {
        RegistroHuespedesResponse r = reporteService.registroHuespedes(desde, hasta);
        return generar(formato, new TablaReporte("Registro de huéspedes", nombreHotel(), r.desde(), r.hasta(),
                List.of(new Columna("Tipo de identificación", 15), new Columna("Identificación", 17),
                        new Columna("Nombres", 34), new Columna("Nacionalidad", 18), new Columna("Habitación", 12),
                        new Columna("Entrada", 17), new Columna("Salida", 17), new Columna("Salida prevista", 12)),
                r.huespedes().stream().map(ExportacionReporteServiceImpl::fila).toList(),
                Arrays.asList(TOTAL, r.total())));
    }

    @Override
    public byte[] ocupacion(LocalDate desde, LocalDate hasta, AgrupacionOcupacion agrupacion,
                            FormatoExportacion formato) {
        OcupacionResponse r = reporteService.ocupacion(desde, hasta, agrupacion);
        boolean mensual = agrupacion == AgrupacionOcupacion.MENSUAL;
        return generar(formato, new TablaReporte("Registro de ocupación " + (mensual ? "mensual" : "diaria"),
                nombreHotel(), r.desde(), r.hasta(),
                List.of(new Columna(mensual ? "Mes" : "Fecha", 12), new Columna("Noches ocupadas", 13),
                        new Columna("Noches disponibles", 13), new Columna("Ocupación (%)", 13),
                        new Columna("Ingreso de las noches sin IVA (USD)", 19),
                        new Columna("Tarifa promedio (USD)", 16),
                        new Columna("Ingreso por habitación disponible (USD)", 20)),
                r.periodos().stream().map(p -> fila(mensual ? YearMonth.parse(p.periodo())
                        : LocalDate.parse(p.periodo()), p)).toList(),
                fila(TOTAL, r.total())));
    }

    private static List<Object> fila(LineaDiarioResponse l) {
        return Arrays.asList(l.fecha(), l.numeroAsiento(), l.cuentaCodigo(), l.cuentaNombre(), l.detalle(),
                l.debe(), l.haber());
    }

    /** La salida queda vacía mientras el huésped sigue alojado. */
    private static List<Object> fila(HuespedRegistradoResponse h) {
        String tipo = TipoIdentificacion.CEDULA.name().equals(h.tipoIdentificacion()) ? "Cédula" : "Pasaporte";
        return Arrays.asList(tipo, h.identificacion(), h.nombres(), h.nacionalidad(), h.habitacion(),
                enHotel(h.entrada()), enHotel(h.salida()), h.salidaPrevista());
    }

    private static List<Object> fila(Object periodo, OcupacionPeriodoResponse p) {
        return Arrays.asList(periodo, p.ocupadas(), p.disponibles(), p.porcentajeOcupacion(), p.ingresoNoches(),
                p.tarifaPromedio(), p.ingresoPorHabitacionDisponible());
    }

    private static LocalDateTime enHotel(OffsetDateTime instante) {
        return instante == null ? null : instante.atZoneSameInstant(ZONA_HOTEL).toLocalDateTime();
    }

    private String nombreHotel() {
        return parametroHotelRepository
                .findFirstByVigenteDesdeLessThanEqualOrderByVigenteDesdeDesc(OffsetDateTime.now(clock))
                .map(ParametroHotel::getNombreHotel)
                .orElseThrow(() -> new ReglaNegocioException("No hay parámetros del hotel configurados"));
    }

    private static byte[] generar(FormatoExportacion formato, TablaReporte tabla) {
        return switch (formato) {
            case PDF -> ReportePdf.generar(tabla);
            case XLSX -> ReporteXlsx.generar(tabla);
        };
    }
}
