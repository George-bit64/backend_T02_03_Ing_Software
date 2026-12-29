package ec.edu.ups.sgrh.service;

import ec.edu.ups.sgrh.exception.ConflictoException;
import ec.edu.ups.sgrh.exception.RecursoNoEncontradoException;
import ec.edu.ups.sgrh.exception.ReglaNegocioException;
import ec.edu.ups.sgrh.integration.PasarelaSRI;
import ec.edu.ups.sgrh.integration.RespuestaSRI;
import ec.edu.ups.sgrh.model.Cliente;
import ec.edu.ups.sgrh.model.EstadoFactura;
import ec.edu.ups.sgrh.model.EstadoReserva;
import ec.edu.ups.sgrh.model.Factura;
import ec.edu.ups.sgrh.model.ParametroHotel;
import ec.edu.ups.sgrh.model.Reserva;
import ec.edu.ups.sgrh.model.TipoIdentificacion;
import ec.edu.ups.sgrh.model.Usuario;
import ec.edu.ups.sgrh.repository.ClienteRepository;
import ec.edu.ups.sgrh.repository.FacturaRepository;
import ec.edu.ups.sgrh.repository.ReservaHabitacionRepository;
import ec.edu.ups.sgrh.repository.ReservaRepository;
import ec.edu.ups.sgrh.request.FacturaRequest;
import ec.edu.ups.sgrh.response.FacturaResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.InOrder;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.transaction.PlatformTransactionManager;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/** Por defecto, la reserva cuesta 115.00 (100.00 más el 15 %) y el SRI autoriza. */
class FacturaServiceImplTest {

    private static final Clock RELOJ =
            Clock.fixed(Instant.parse("2026-12-28T15:00:00Z"), ZoneId.of("America/Guayaquil"));

    private final UUID actor = UUID.randomUUID();
    private final UUID reservaId = UUID.randomUUID();
    private final Reserva reserva = new Reserva();
    private final ParametroHotel parametro = new ParametroHotel();
    private Factura guardada;

    private FacturaRepository facturas;
    private ReservaRepository reservas;
    private ReservaHabitacionRepository habitaciones;
    private ClienteRepository clientes;
    private RegistroBitacoraService bitacora;
    private PasarelaSRI sri;
    private PlatformTransactionManager transacciones;
    private FacturaServiceImpl service;

    @BeforeEach
    void preparar() {
        facturas = mock(FacturaRepository.class);
        reservas = mock(ReservaRepository.class);
        habitaciones = mock(ReservaHabitacionRepository.class);
        clientes = mock(ClienteRepository.class);
        bitacora = mock(RegistroBitacoraService.class);
        sri = mock(PasarelaSRI.class);
        transacciones = mock(PlatformTransactionManager.class);
        service = new FacturaServiceImpl(facturas, reservas, habitaciones, clientes, bitacora, sri, transacciones,
                RELOJ);

        parametro.setNombreHotel("Hotel");
        parametro.setRuc("0190001237001");
        parametro.setPorcentajeIva(new BigDecimal("15.00"));
        parametro.setMaxConsumidorFinal(new BigDecimal("50.00"));
        reserva.setId(reservaId);
        reserva.setCodigo("RES-AAAA2222");
        reserva.setEstado(EstadoReserva.FINALIZADA);
        reserva.setParametro(parametro);
        reserva.setCliente(cliente("Persona <Ficticia> & Cía\u0007"));
        when(reservas.buscarConBloqueo(reservaId)).thenReturn(Optional.of(reserva));
        when(habitaciones.sumarPrecios(reservaId)).thenReturn(new BigDecimal("100.00"));
        when(facturas.buscarUltimoNumero(anyString())).thenReturn(Optional.empty());
        when(facturas.saveAndFlush(any())).thenAnswer(inv -> {
            guardada = inv.getArgument(0);
            guardada.setId(UUID.randomUUID());
            return guardada;
        });
        when(facturas.tomarParaEnviar(any(), anyInt())).thenAnswer(inv -> Optional.of(guardada));
        when(sri.enviar(any())).thenReturn(RespuestaSRI.autorizada("AUT-1"));
    }

    private static Cliente cliente(String nombres) {
        Cliente c = new Cliente();
        c.setId(UUID.randomUUID());
        c.setNombresRazonSocial(nombres);
        c.setTipoIdentificacion(TipoIdentificacion.PASAPORTE);
        c.setIdentificacion("PAS123");
        return c;
    }

    private void existe(EstadoFactura estado, int intentos) {
        guardada = new Factura();
        guardada.setId(UUID.randomUUID());
        guardada.setReserva(reserva);
        guardada.setEstado(estado);
        guardada.setIntentosEnvio(intentos);
        guardada.setXmlFirmado("<x/>");
        when(facturas.findById(guardada.getId())).thenReturn(Optional.of(guardada));
        when(facturas.buscarConBloqueo(guardada.getId())).thenReturn(Optional.of(guardada));
    }

    // ---------- Importes ----------

    /** RF-20: 10 casos calculados a mano; IVA redondeado a 2 decimales, mitad hacia arriba. */
    @ParameterizedTest(name = "noches {0} con IVA {1} %")
    @CsvSource({
            "100.00,                      15.00, 100.00,  15.00,  115.00",
            "80.00 80.00 100.00 100.00,   15.00, 360.00,  54.00,  414.00",
            "33.35,                       15.00, 33.35,   5.00,   38.35",
            "0.30,                        15.00, 0.30,    0.05,   0.35",
            "10.03 10.03,                 15.00, 20.06,   3.01,   23.07",
            "45.90 45.90 45.90,           15.00, 137.70,  20.66,  158.36",
            "99.99 99.99 99.99 99.99 99.99 99.99 99.99, 15.00, 699.93, 104.99, 804.92",
            "85.55,                       12.50, 85.55,   10.69,  96.24",
            "1250.75,                     12.00, 1250.75, 150.09, 1400.84",
            "75.25 24.75,                 0.00,  100.00,  0.00,   100.00"
    })
    void importesDeLaFactura(String noches, BigDecimal porcentajeIva, BigDecimal subtotal, BigDecimal iva,
                             BigDecimal total) {
        parametro.setPorcentajeIva(porcentajeIva);
        when(habitaciones.sumarPrecios(reservaId)).thenReturn(Arrays.stream(noches.split(" "))
                .map(BigDecimal::new).reduce(BigDecimal.ZERO, BigDecimal::add));
        FacturaResponse r = service.emitir(reservaId, null, actor);
        assertEquals(List.of(subtotal, new BigDecimal("0.00"), iva, total),
                List.of(r.subtotal(), r.descuento(), r.iva(), r.total()));
    }

    // ---------- Emisión ----------

    @Test
    void guardaYConfirmaAntesDeLlamarAlSri() {
        FacturaResponse r = service.emitir(reservaId, null, actor);
        assertEquals("AUTORIZADA AUT-1 1", r.estado() + " " + r.numeroAutorizacion() + " " + r.intentosEnvio());
        assertEquals("001-001-000000001", r.numero());
        assertEquals(reserva.getCliente().getId(), r.clienteId());
        assertNull(r.motivoRechazo());
        var orden = inOrder(facturas, transacciones, sri);
        orden.verify(facturas).bloquearNumeracion(anyLong());
        orden.verify(facturas).buscarUltimoNumero("001-001-");
        orden.verify(facturas).saveAndFlush(any());
        orden.verify(transacciones).commit(any());
        orden.verify(facturas).tomarParaEnviar(r.id(), 0);
        orden.verify(sri).enviar(any());
        orden.verify(transacciones).commit(any());
        verify(bitacora).registrar(actor, AccionBitacora.CREAR, "Factura", r.id().toString());
        verify(bitacora).registrar(actor, AccionBitacora.AUTORIZAR, "Factura", r.id().toString());
    }

    @Test
    void elXmlSeDeclaraSimuladoYEscapaLosDatos() {
        service.emitir(reservaId, null, actor);
        String xml = guardada.getXmlFirmado();
        assertTrue(xml.contains(ComprobanteXml.AVISO));
        assertTrue(xml.contains("simulado=\"true\"") && xml.contains("<firmaSimulada"));
        assertTrue(xml.contains("<comprador>Persona &lt;Ficticia&gt; &amp; Cía </comprador>"));
        assertTrue(xml.contains("<total>115.00</total>"));
        assertFalse(guardada.toString().contains("Ficticia"));
    }

    @Test
    void continuaLaNumeracion() {
        when(facturas.buscarUltimoNumero("001-001-")).thenReturn(Optional.of("001-001-000000099"));
        assertEquals("001-001-000000100", service.emitir(reservaId, null, actor).numero());
    }

    @Test
    void aNombreDeOtroCliente() {
        Cliente empresa = cliente("Empresa");
        when(clientes.findById(empresa.getId())).thenReturn(Optional.of(empresa));
        assertEquals(empresa.getId(),
                service.emitir(reservaId, new FacturaRequest(empresa.getId(), false), actor).clienteId());
        rechaza422(new FacturaRequest(UUID.randomUUID(), null), "clienteId");
        rechaza422(new FacturaRequest(empresa.getId(), true), "consumidorFinal");
    }

    /** RN-06: se admite el total igual al máximo. */
    @Test
    void consumidorFinalEnElLimite() {
        parametro.setMaxConsumidorFinal(new BigDecimal("114.99"));
        rechaza422(new FacturaRequest(null, true), "consumidorFinal");
        verify(facturas, never()).saveAndFlush(any());
        verifyNoInteractions(bitacora, sri);

        parametro.setMaxConsumidorFinal(new BigDecimal("115.00"));
        assertNull(service.emitir(reservaId, new FacturaRequest(null, true), actor).clienteId());
        assertTrue(guardada.getXmlFirmado().contains("CONSUMIDOR FINAL"));
    }

    private void rechaza422(FacturaRequest request, String campo) {
        assertEquals(campo, assertThrows(ReglaNegocioException.class,
                () -> service.emitir(reservaId, request, actor)).getCampo());
    }

    @ParameterizedTest
    @EnumSource(value = EstadoReserva.class, names = "FINALIZADA", mode = EnumSource.Mode.EXCLUDE)
    void soloFacturaReservasFinalizadas(EstadoReserva estado) {
        reserva.setEstado(estado);
        assertThrows(ConflictoException.class, () -> service.emitir(reservaId, null, actor));
        verifyNoInteractions(facturas, bitacora, sri);
    }

    @Test
    void conFacturaVigenteOSinReservaNoEmite() {
        when(facturas.existsByReservaIdAndEstadoNotIn(eq(reservaId), any())).thenReturn(true);
        assertThrows(ConflictoException.class, () -> service.emitir(reservaId, null, actor));
        assertThrows(RecursoNoEncontradoException.class, () -> service.emitir(UUID.randomUUID(), null, actor));
        verifyNoInteractions(bitacora, sri);
    }

    // ---------- Resultados del SRI ----------

    @Test
    void rechazadaDevuelveElMotivo() {
        when(sri.enviar(any())).thenReturn(RespuestaSRI.rechazada("RUC inválido"));
        FacturaResponse r = service.emitir(reservaId, null, actor);
        assertEquals("RECHAZADA RUC inválido", r.estado() + " " + r.motivoRechazo());
        assertNull(r.numeroAutorizacion());
        assertFalse(r.toString().contains("RUC"));
        verify(bitacora).registrar(actor, AccionBitacora.RECHAZAR, "Factura", r.id().toString());
    }

    @Test
    void unaExcepcionDelAdaptadorEquivaleASinRespuesta() {
        when(sri.enviar(any())).thenThrow(new IllegalStateException("sin conexión"));
        FacturaResponse r = service.emitir(reservaId, null, actor);
        assertEquals("PENDIENTE_ENVIO 1", r.estado() + " " + r.intentosEnvio());
        verify(bitacora).registrar(actor, AccionBitacora.DEJAR_PENDIENTE_ENVIO, "Factura", r.id().toString());
    }

    @Test
    void siFallaElRegistroDelEnvioLaFacturaIgualSeDevuelve() {
        doThrow(new QueryTimeoutException("x")).when(facturas).tomarParaEnviar(any(), anyInt());
        assertEquals("GENERADA 0", resumen(service.emitir(reservaId, null, actor)));
    }

    @Test
    void siLaTareaSeAdelantaDevuelveLoGuardado() {
        existe(EstadoFactura.ERROR_ENVIO, 144);
        when(facturas.tomarParaEnviar(any(), anyInt())).thenReturn(Optional.empty());
        assertEquals("PENDIENTE_ENVIO 0", resumen(service.reenviar(guardada.getId(), actor)));
        verifyNoInteractions(sri);
    }

    private static String resumen(FacturaResponse r) {
        return r.estado() + " " + r.intentosEnvio();
    }

    // ---------- Reintentos y reenvío ----------

    private record PorEnviar(UUID getId, int getIntentos) implements FacturaRepository.PorEnviar {
    }

    private void reintentar(FacturaRepository.PorEnviar... pendientes) {
        when(facturas.buscarPorEnviar(OffsetDateTime.now(RELOJ), 10)).thenReturn(List.of(pendientes));
        service.reintentarEnvios();
    }

    /** 144 intentos son 24 horas. */
    @ParameterizedTest
    @CsvSource({"1, PENDIENTE_ENVIO", "142, PENDIENTE_ENVIO", "143, ERROR_ENVIO"})
    void seAgotaEnElIntento144(int previos, EstadoFactura esperado) {
        existe(EstadoFactura.PENDIENTE_ENVIO, previos);
        when(sri.enviar(any())).thenReturn(RespuestaSRI.sinRespuesta());
        reintentar(new PorEnviar(guardada.getId(), previos));
        assertEquals(esperado, guardada.getEstado());
        assertEquals(previos + 1, guardada.getIntentosEnvio());
        verify(bitacora, esperado == EstadoFactura.ERROR_ENVIO ? times(1) : never()).registrar(Usuario.ID_SISTEMA,
                AccionBitacora.AGOTAR_ENVIO, "Factura", guardada.getId().toString());
        verifyNoMoreInteractions(bitacora);
    }

    @Test
    void unaFacturaConErrorNoDetieneALasDemas() {
        existe(EstadoFactura.PENDIENTE_ENVIO, 3);
        UUID conError = UUID.randomUUID();
        when(facturas.tomarParaEnviar(eq(conError), anyInt())).thenThrow(new QueryTimeoutException("x"));
        reintentar(new PorEnviar(conError, 1), new PorEnviar(guardada.getId(), 3));
        assertEquals(EstadoFactura.AUTORIZADA, guardada.getEstado());
        verify(bitacora).registrar(Usuario.ID_SISTEMA, AccionBitacora.AUTORIZAR, "Factura",
                guardada.getId().toString());
    }

    @ParameterizedTest
    @EnumSource(EstadoFactura.class)
    void soloSeReenviaDesdeErrorDeEnvio(EstadoFactura estado) {
        existe(estado, 144);
        UUID id = guardada.getId();
        when(sri.enviar(any())).thenReturn(RespuestaSRI.sinRespuesta());
        if (estado == EstadoFactura.ERROR_ENVIO) {
            assertEquals("PENDIENTE_ENVIO 1", resumen(service.reenviar(id, actor)));
            verify(facturas).tomarParaEnviar(id, 0);
            verify(bitacora).registrar(actor, AccionBitacora.REENVIAR, "Factura", id.toString());
        } else {
            assertThrows(ConflictoException.class, () -> service.reenviar(id, actor));
            assertEquals(144, guardada.getIntentosEnvio());
            verifyNoInteractions(bitacora, sri);
        }
    }

    @Test
    void inexistentes() {
        UUID id = UUID.randomUUID();
        assertThrows(RecursoNoEncontradoException.class, () -> service.obtener(id));
        assertThrows(RecursoNoEncontradoException.class, () -> service.reenviar(id, actor));
        assertThrows(RecursoNoEncontradoException.class, () -> service.listar(id, null));
    }

    // ---------- Consulta ----------

    @Test
    void obtenerYListarDevuelvenLosDatosGuardados() {
        existe(EstadoFactura.AUTORIZADA, 2);
        OffsetDateTime emision = OffsetDateTime.now(RELOJ);
        guardada.setCliente(reserva.getCliente());
        guardada.setNumero("001-001-000000007");
        guardada.setFechaEmision(emision);
        guardada.setSubtotal(new BigDecimal("100.00"));
        guardada.setDescuento(new BigDecimal("0.00"));
        guardada.setIva(new BigDecimal("15.00"));
        guardada.setTotal(new BigDecimal("115.00"));
        guardada.setNumeroAutorizacion("AUT-7");
        when(reservas.existsById(reservaId)).thenReturn(true);
        when(facturas.findByReservaId(reservaId, PageRequest.of(1, 5, Sort.by("numero"))))
                .thenReturn(new PageImpl<>(List.of(guardada)));
        FacturaResponse esperada = new FacturaResponse(guardada.getId(), reservaId, reserva.getCliente().getId(),
                "001-001-000000007", emision, new BigDecimal("100.00"), new BigDecimal("0.00"),
                new BigDecimal("15.00"), new BigDecimal("115.00"), "AUTORIZADA", "AUT-7", 2, null);
        assertThat(service.obtener(guardada.getId())).isEqualTo(esperada);
        assertThat(service.listar(reservaId, PageRequest.of(1, 5, Sort.by("total")))).containsExactly(esperada);
        verifyNoInteractions(bitacora, sri);
    }

    // ---------- Concurrencia y datos personales ----------

    /** De dos emisiones simultáneas, la segunda espera y ya encuentra la factura de la primera. */
    @Test
    void emitirBloqueaLaReservaAntesDeBuscarUnaFacturaVigente() {
        service.emitir(reservaId, null, actor);
        InOrder orden = inOrder(reservas, facturas);
        orden.verify(reservas).buscarConBloqueo(reservaId);
        orden.verify(facturas).existsByReservaIdAndEstadoNotIn(reservaId,
                EnumSet.of(EstadoFactura.ANULADA, EstadoFactura.RECHAZADA));
        orden.verify(facturas).saveAndFlush(any());
    }

    /** RNF-07: el mensaje de la excepción puede incluir el XML, que lleva los datos del cliente. */
    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void elLogDeUnFalloDelSriNoMuestraDatosDelCliente(CapturedOutput salida) {
        when(sri.enviar(any())).thenAnswer(inv -> {
            throw new IllegalStateException("sin conexión: " + inv.getArgument(0));
        });
        FacturaResponse r = service.emitir(reservaId, null, actor);
        assertThat(salida).contains(r.id().toString(), "IllegalStateException")
                .doesNotContain("Ficticia", "PAS123");
    }
}
