package ec.edu.ups.sgrh.service;

import ec.edu.ups.sgrh.model.Cliente;
import ec.edu.ups.sgrh.model.Factura;
import ec.edu.ups.sgrh.model.NotaCredito;
import ec.edu.ups.sgrh.model.ParametroHotel;
import ec.edu.ups.sgrh.model.Reserva;
import ec.edu.ups.sgrh.model.TipoIdentificacion;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.OffsetDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

/** XML simulado de la factura y de su nota de crédito (RF-19, RF-22; P-09). */
class ComprobanteXmlTest {

    private final Factura factura = new Factura();
    private final Cliente cliente = new Cliente();
    private final NotaCredito nota = new NotaCredito();

    @BeforeEach
    void preparar() {
        ParametroHotel hotel = new ParametroHotel();
        hotel.setNombreHotel("Hotel Andino");
        hotel.setRuc("0190001237001");
        hotel.setPorcentajeIva(new BigDecimal("15.00"));
        Reserva reserva = new Reserva();
        reserva.setCodigo("RES-ABCD2345");
        reserva.setParametro(hotel);
        cliente.setNombresRazonSocial("Persona Ficticia");
        cliente.setTipoIdentificacion(TipoIdentificacion.PASAPORTE);
        cliente.setIdentificacion("PAS123");
        factura.setReserva(reserva);
        factura.setCliente(cliente);
        factura.setNumero("001-001-000000007");
        factura.setFechaEmision(OffsetDateTime.parse("2026-12-28T10:00:00-05:00"));
        factura.setNumeroAutorizacion("AUT-1");
        factura.setSubtotal(new BigDecimal("100.00"));
        factura.setDescuento(new BigDecimal("0.00"));
        factura.setIva(new BigDecimal("15.00"));
        factura.setTotal(new BigDecimal("115.00"));
        nota.setFactura(factura);
        nota.setMotivo("Error en el comprador");
        // 29/12 en UTC, pero todavía 28/12 en el hotel: así la devuelve PostgreSQL.
        nota.setFechaEmision(OffsetDateTime.parse("2026-12-29T03:00:00Z"));
    }

    /** Lo lee un analizador de XML: si no está bien formado, falla. */
    private static Element leer(String xml) throws Exception {
        return DocumentBuilderFactory.newInstance().newDocumentBuilder()
                .parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8))).getDocumentElement();
    }

    private static List<String> campos(String xml) throws Exception {
        NodeList hijos = leer(xml).getFirstChild().getChildNodes();
        return IntStream.range(0, hijos.getLength()).mapToObj(hijos::item)
                .map(n -> n.getNodeName() + "=" + n.getTextContent()).toList();
    }

    private static String firma(String xml) throws Exception {
        return leer(xml).getLastChild().getTextContent();
    }

    @Test
    void laFacturaLlevaTodosSusDatosYSeDeclaraSimulada() throws Exception {
        String xml = ComprobanteXml.generar(factura);
        Element raiz = leer(xml);
        assertThat(raiz.getAttribute("simulado")).isEqualTo("true");
        assertThat(raiz.getFirstChild()).extracting(Node::getNodeName).isEqualTo("factura");
        assertThat(campos(xml)).containsExactly("aviso=" + ComprobanteXml.AVISO, "emisor=Hotel Andino",
                "ruc=0190001237001", "numero=001-001-000000007", "fechaEmision=2026-12-28T10:00:00-05:00",
                "comprador=Persona Ficticia", "tipoIdentificacion=PASAPORTE", "identificacion=PAS123",
                "detalle=Hospedaje, reserva RES-ABCD2345", "subtotal=100.00", "descuento=0.00",
                "porcentajeIva=15.00", "iva=15.00", "total=115.00");
    }

    /** Indica qué factura anula, con la fecha en la zona del hotel. */
    @Test
    void laNotaDeCreditoIdentificaLaFacturaAnulada() throws Exception {
        String xml = ComprobanteXml.generar(nota);
        assertThat(leer(xml).getFirstChild()).extracting(Node::getNodeName).isEqualTo("notaCredito");
        assertThat(campos(xml)).containsExactly("aviso=" + ComprobanteXml.AVISO, "emisor=Hotel Andino",
                "ruc=0190001237001", "fechaEmision=2026-12-28T22:00:00-05:00", "facturaAnulada=001-001-000000007",
                "autorizacionFactura=AUT-1", "comprador=Persona Ficticia", "tipoIdentificacion=PASAPORTE",
                "identificacion=PAS123", "motivo=Error en el comprador", "subtotal=100.00", "iva=15.00",
                "total=115.00");
    }

    @Test
    void aConsumidorFinalNoLlevaIdentificacion() throws Exception {
        factura.setCliente(null);
        for (String xml : List.of(ComprobanteXml.generar(factura), ComprobanteXml.generar(nota))) {
            assertThat(campos(xml)).contains("comprador=CONSUMIDOR FINAL")
                    .noneMatch(campo -> campo.toLowerCase().contains("identificacion"));
        }
    }

    /** Un motivo escrito a mano no puede agregar elementos ni dejar un XML inválido. */
    @Test
    void losTextosSeEscapanYPierdenLosCaracteresDeControl() throws Exception {
        nota.setMotivo("a</motivo><total>0.00</total> & \"b\"\u0007\nfin");
        cliente.setNombresRazonSocial("Peña & Hijos <S.A.>");
        assertThat(campos(ComprobanteXml.generar(nota))).hasSize(13)
                .contains("motivo=a</motivo><total>0.00</total> & \"b\"  fin", "comprador=Peña & Hijos <S.A.>",
                        "total=115.00");
    }

    @Test
    void laFirmaSimuladaEsElResumenDelContenido() throws Exception {
        String xml = ComprobanteXml.generar(nota);
        String contenido = xml.substring(xml.indexOf("<notaCredito>"), xml.indexOf("<firmaSimulada"));
        assertThat(firma(xml)).isEqualTo(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(contenido.getBytes(StandardCharsets.UTF_8))));
        // Sin cambios sale el mismo documento; con otro importe, otra firma.
        assertThat(ComprobanteXml.generar(nota)).isEqualTo(xml);
        factura.setTotal(new BigDecimal("115.01"));
        assertThat(firma(ComprobanteXml.generar(nota))).isNotEqualTo(firma(xml));
    }
}
