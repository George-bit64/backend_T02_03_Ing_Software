package ec.edu.ups.sgrh.service;

import ec.edu.ups.sgrh.exception.ConflictoException;
import ec.edu.ups.sgrh.exception.RecursoNoEncontradoException;
import ec.edu.ups.sgrh.integration.PasarelaSRI;
import ec.edu.ups.sgrh.integration.RespuestaSRI;
import ec.edu.ups.sgrh.model.Cliente;
import ec.edu.ups.sgrh.model.EstadoFactura;
import ec.edu.ups.sgrh.model.EstadoNotaCredito;
import ec.edu.ups.sgrh.model.Factura;
import ec.edu.ups.sgrh.model.NotaCredito;
import ec.edu.ups.sgrh.model.ParametroHotel;
import ec.edu.ups.sgrh.model.Reserva;
import ec.edu.ups.sgrh.model.TipoIdentificacion;
import ec.edu.ups.sgrh.repository.FacturaRepository;
import ec.edu.ups.sgrh.repository.NotaCreditoRepository;
import ec.edu.ups.sgrh.request.NotaCreditoRequest;
import ec.edu.ups.sgrh.response.NotaCreditoResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.transaction.PlatformTransactionManager;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/** Anulación de una factura con nota de crédito (RF-22, DA-02). Por defecto, el SRI autoriza. */
class NotaCreditoServiceImplTest {

    private static final Clock RELOJ =
            Clock.fixed(Instant.parse("2026-12-28T15:00:00.123456789Z"), ZoneId.of("America/Guayaquil"));
    private static final OffsetDateTime AHORA = OffsetDateTime.parse("2026-12-28T10:00:00.123456-05:00");
    private static final NotaCreditoRequest REQUEST = new NotaCreditoRequest("  Motivo privado ");

    private final UUID actor = UUID.randomUUID();
    private final UUID facturaId = UUID.randomUUID();
    private final UUID notaId = UUID.randomUUID();
    private final NotaCreditoRepository notas = mock(NotaCreditoRepository.class);
    private final FacturaRepository facturas = mock(FacturaRepository.class);
    private final RegistroBitacoraService bitacora = mock(RegistroBitacoraService.class);
    private final PasarelaSRI sri = mock(PasarelaSRI.class);
    private final PlatformTransactionManager transacciones = mock(PlatformTransactionManager.class);
    private final NotaCreditoServiceImpl service =
            new NotaCreditoServiceImpl(notas, facturas, bitacora, sri, transacciones, RELOJ);
    private final Factura factura = new Factura();
    private final Cliente cliente = new Cliente();

    @BeforeEach
    void preparar() {
        ParametroHotel hotel = new ParametroHotel();
        hotel.setNombreHotel("Hotel");
        hotel.setRuc("0190001237001");
        Reserva reserva = new Reserva();
        reserva.setParametro(hotel);
        cliente.setNombresRazonSocial("Persona Ficticia");
        cliente.setTipoIdentificacion(TipoIdentificacion.PASAPORTE);
        cliente.setIdentificacion("PAS123");
        factura.setId(facturaId);
        factura.setReserva(reserva);
        factura.setCliente(cliente);
        factura.setNumero("001-001-000000001");
        factura.setNumeroAutorizacion("AUT-F");
        factura.setSubtotal(new BigDecimal("100.00"));
        factura.setIva(new BigDecimal("15.00"));
        factura.setTotal(new BigDecimal("115.00"));
        factura.setEstado(EstadoFactura.AUTORIZADA);
        when(facturas.buscarConBloqueo(facturaId)).thenReturn(Optional.of(factura));
        when(facturas.existsById(facturaId)).thenReturn(true);
        when(notas.saveAndFlush(any())).thenAnswer(inv -> {
            NotaCredito nota = inv.getArgument(0);
            nota.setId(notaId);
            when(notas.tomarParaEnviar(notaId)).thenReturn(Optional.of(nota));
            return nota;
        });
        when(sri.enviar(any())).thenReturn(RespuestaSRI.autorizada("AUT-N"));
    }

    private NotaCredito existe(EstadoNotaCredito estado) {
        NotaCredito nota = new NotaCredito();
        nota.setId(notaId);
        nota.setFactura(factura);
        nota.setMotivo("Motivo privado");
        nota.setFechaEmision(AHORA);
        nota.setEstado(estado);
        when(notas.buscarConBloqueo(facturaId)).thenReturn(Optional.of(nota));
        when(notas.buscarPorFactura(facturaId)).thenReturn(Optional.of(nota));
        when(notas.tomarParaEnviar(notaId)).thenReturn(Optional.of(nota));
        return nota;
    }

    private NotaCreditoResponse respuesta(String estadoFactura, String estado, String autorizacion, String rechazo) {
        return new NotaCreditoResponse(notaId, facturaId, estadoFactura, "Motivo privado", AHORA, estado,
                autorizacion, rechazo);
    }

    // ---------- Emisión ----------

    @Test
    void autorizadaAnulaLaFacturaYSeGuardaAntesDeLlamarAlSri() {
        assertThat(service.emitir(facturaId, REQUEST, actor))
                .isEqualTo(respuesta("ANULADA", "AUTORIZADA", "AUT-N", null));
        assertThat(factura.getEstado()).isEqualTo(EstadoFactura.ANULADA);
        assertThat(factura.getNumeroAutorizacion()).isEqualTo("AUT-F");

        InOrder orden = inOrder(facturas, notas, transacciones, sri);
        orden.verify(facturas).buscarConBloqueo(facturaId);
        orden.verify(notas).existsByFacturaId(facturaId);
        orden.verify(notas).saveAndFlush(any());
        orden.verify(transacciones).commit(any());
        orden.verify(notas).tomarParaEnviar(notaId);
        orden.verify(sri).enviar(any());
        orden.verify(transacciones).commit(any());
        verify(bitacora).registrar(actor, AccionBitacora.CREAR, "NotaCredito", notaId.toString());
        verify(bitacora).registrar(actor, AccionBitacora.AUTORIZAR, "NotaCredito", notaId.toString());
        verify(bitacora).registrar(actor, AccionBitacora.ANULAR, "Factura", facturaId.toString());
        verifyNoMoreInteractions(bitacora);
    }

    @ParameterizedTest
    @EnumSource(value = EstadoFactura.class, names = "AUTORIZADA", mode = EnumSource.Mode.EXCLUDE)
    void soloSeAnulaUnaFacturaAutorizada(EstadoFactura estado) {
        factura.setEstado(estado);
        assertThatExceptionOfType(ConflictoException.class)
                .isThrownBy(() -> service.emitir(facturaId, REQUEST, actor))
                .withMessage("La factura está " + estado + "; solo se anula una factura AUTORIZADA");
        assertThat(factura.getEstado()).isEqualTo(estado);
        noSeGuardaNiSeEnvia();
    }

    @Test
    void unaFacturaTieneUnaSolaNota() {
        when(notas.existsByFacturaId(facturaId)).thenReturn(true);
        assertThatExceptionOfType(ConflictoException.class)
                .isThrownBy(() -> service.emitir(facturaId, REQUEST, actor))
                .withMessageContaining("ya tiene una nota de crédito");
        noSeGuardaNiSeEnvia();
    }

    private void noSeGuardaNiSeEnvia() {
        verify(notas, never()).saveAndFlush(any());
        verifyNoInteractions(bitacora, sri);
    }

    // ---------- Resultados del SRI: sin autorización, la factura sigue vigente ----------

    @Test
    void rechazadaDevuelveElMotivoYNoAnulaLaFactura() {
        when(sri.enviar(any())).thenReturn(RespuestaSRI.rechazada("RUC inválido"));
        assertThat(service.emitir(facturaId, REQUEST, actor))
                .isEqualTo(respuesta("AUTORIZADA", "RECHAZADA", null, "RUC inválido"));
        assertThat(factura.getEstado()).isEqualTo(EstadoFactura.AUTORIZADA);
        verify(bitacora).registrar(actor, AccionBitacora.CREAR, "NotaCredito", notaId.toString());
        verify(bitacora).registrar(actor, AccionBitacora.RECHAZAR, "NotaCredito", notaId.toString());
        verifyNoMoreInteractions(bitacora);
    }

    /** RNF-07: el mensaje de la excepción puede incluir el XML, que lleva los datos del cliente. */
    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void siElSriFallaQuedaPendienteSinDatosEnElLog(CapturedOutput salida) {
        when(sri.enviar(any())).thenAnswer(inv -> {
            throw new IllegalStateException("sin conexión: " + inv.getArgument(0));
        });
        assertThat(service.emitir(facturaId, REQUEST, actor))
                .isEqualTo(respuesta("AUTORIZADA", "PENDIENTE_ENVIO", null, null));
        assertThat(salida).contains(notaId.toString(), "IllegalStateException")
                .doesNotContain("Ficticia", "PAS123", "Motivo privado");
        verify(bitacora).registrar(actor, AccionBitacora.CREAR, "NotaCredito", notaId.toString());
        verifyNoMoreInteractions(bitacora);
    }

    /** La nota ya está guardada: quien la emitió la recibe pendiente y puede reenviarla. */
    @Test
    void siFallaElRegistroDelEnvioLaNotaIgualSeDevuelve() {
        when(transacciones.getTransaction(any())).thenReturn(null).thenThrow(new QueryTimeoutException("x"));
        assertThat(service.emitir(facturaId, REQUEST, actor))
                .isEqualTo(respuesta("AUTORIZADA", "PENDIENTE_ENVIO", null, null));
        verify(notas).saveAndFlush(any());
        verifyNoInteractions(sri);
    }

    // ---------- Reenvío y consulta ----------

    /** Usa la misma fila y genera otra vez el XML, con los datos ya corregidos del cliente. */
    @ParameterizedTest
    @EnumSource(value = EstadoNotaCredito.class, names = "AUTORIZADA", mode = EnumSource.Mode.EXCLUDE)
    void reenviarUsaLaMismaNotaYLosDatosActuales(EstadoNotaCredito estado) {
        existe(estado);
        cliente.setNombresRazonSocial("Nombre Corregido");
        assertThat(service.reenviar(facturaId, actor))
                .isEqualTo(respuesta("ANULADA", "AUTORIZADA", "AUT-N", null));
        ArgumentCaptor<String> xml = ArgumentCaptor.forClass(String.class);
        verify(sri).enviar(xml.capture());
        assertThat(xml.getValue()).contains("<comprador>Nombre Corregido</comprador>");
        verify(notas, never()).saveAndFlush(any());
        verify(bitacora).registrar(actor, AccionBitacora.REENVIAR, "NotaCredito", notaId.toString());
        verify(bitacora).registrar(actor, AccionBitacora.ANULAR, "Factura", facturaId.toString());
    }

    @Test
    void unaRechazadaSinRespuestaAlReenviarQuedaPendiente() {
        NotaCredito nota = existe(EstadoNotaCredito.RECHAZADA);
        when(sri.enviar(any())).thenReturn(RespuestaSRI.sinRespuesta());
        assertThat(service.reenviar(facturaId, actor))
                .isEqualTo(respuesta("AUTORIZADA", "PENDIENTE_ENVIO", null, null));
        assertThat(nota.getEstado()).isEqualTo(EstadoNotaCredito.PENDIENTE_ENVIO);
    }

    @Test
    void unaNotaAutorizadaNoSeReenvia() {
        NotaCredito nota = existe(EstadoNotaCredito.AUTORIZADA);
        assertThatExceptionOfType(ConflictoException.class).isThrownBy(() -> service.reenviar(facturaId, actor))
                .withMessage("La nota de crédito ya está AUTORIZADA");
        assertThat(nota.getEstado()).isEqualTo(EstadoNotaCredito.AUTORIZADA);
        noSeGuardaNiSeEnvia();
    }

    @Test
    void siOtraPeticionSeAdelantaDevuelveLoGuardadoSinEnviarDosVeces() {
        NotaCredito nota = existe(EstadoNotaCredito.PENDIENTE_ENVIO);
        when(notas.tomarParaEnviar(notaId)).thenAnswer(inv -> {
            nota.setEstado(EstadoNotaCredito.AUTORIZADA);
            nota.setNumeroAutorizacion("AUT-OTRA");
            factura.setEstado(EstadoFactura.ANULADA);
            return Optional.empty();
        });
        assertThat(service.reenviar(facturaId, actor))
                .isEqualTo(respuesta("ANULADA", "AUTORIZADA", "AUT-OTRA", null));
        verifyNoInteractions(sri);
    }

    @Test
    void obtenerDevuelveLaNotaDeLaFactura() {
        existe(EstadoNotaCredito.RECHAZADA);
        // El motivo del rechazo no se guarda: solo lo ve quien hizo el envío.
        assertThat(service.obtener(facturaId)).isEqualTo(respuesta("AUTORIZADA", "RECHAZADA", null, null));
        verifyNoInteractions(bitacora, sri);
    }

    @Test
    void distingueLaFacturaInexistenteDeLaQueNoTieneNota() {
        UUID otra = UUID.randomUUID();
        for (UUID id : new UUID[]{facturaId, otra}) {
            String mensaje = id.equals(otra) ? "La factura no existe" : "La factura no tiene nota de crédito";
            assertThatExceptionOfType(RecursoNoEncontradoException.class)
                    .isThrownBy(() -> service.obtener(id)).withMessage(mensaje);
            assertThatExceptionOfType(RecursoNoEncontradoException.class)
                    .isThrownBy(() -> service.reenviar(id, actor)).withMessage(mensaje);
        }
        assertThatExceptionOfType(RecursoNoEncontradoException.class)
                .isThrownBy(() -> service.emitir(otra, REQUEST, actor)).withMessage("La factura no existe");
        noSeGuardaNiSeEnvia();
    }
}
