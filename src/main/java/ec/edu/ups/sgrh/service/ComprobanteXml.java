package ec.edu.ups.sgrh.service;

import ec.edu.ups.sgrh.model.Cliente;
import ec.edu.ups.sgrh.model.Factura;
import ec.edu.ups.sgrh.model.NotaCredito;
import ec.edu.ups.sgrh.model.ParametroHotel;

import javax.xml.stream.XMLOutputFactory;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.format.DateTimeFormatter;
import java.util.HexFormat;

import static ec.edu.ups.sgrh.config.ClockConfig.ZONA_HOTEL;

/**
 * XML simulado de una factura o de su nota de crédito (P-09). No sigue la ficha técnica del SRI, no
 * tiene clave de acceso y su firma es solo un resumen SHA-256, sin certificado. El propio documento lo
 * indica.
 */
final class ComprobanteXml {

    static final String AVISO = "DOCUMENTO SIMULADO: sin validez tributaria y sin firma electrónica real";

    private ComprobanteXml() {
    }

    static String generar(Factura factura) {
        return firmar(contenido(factura));
    }

    /**
     * La nota no guarda su XML ni su número (P-09): el XML se genera de nuevo en cada envío. Sale igual,
     * salvo que se hayan editado los datos del cliente entre uno y otro.
     */
    static String generar(NotaCredito nota) {
        return firmar(contenido(nota));
    }

    private static String firmar(String contenido) {
        return "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<comprobante simulado=\"true\">" + contenido
                + "<firmaSimulada algoritmo=\"SHA-256\">" + resumen(contenido) + "</firmaSimulada></comprobante>";
    }

    private static String contenido(Factura factura) {
        ParametroHotel hotel = factura.getReserva().getParametro();
        StringWriter texto = new StringWriter();
        try {
            XMLStreamWriter xml = XMLOutputFactory.newInstance().createXMLStreamWriter(texto);
            xml.writeStartElement("factura");
            elemento(xml, "aviso", AVISO);
            elemento(xml, "emisor", hotel.getNombreHotel());
            elemento(xml, "ruc", hotel.getRuc());
            elemento(xml, "numero", factura.getNumero());
            elemento(xml, "fechaEmision", factura.getFechaEmision().format(DateTimeFormatter.ISO_OFFSET_DATE_TIME));
            comprador(xml, factura.getCliente());
            elemento(xml, "detalle", "Hospedaje, reserva " + factura.getReserva().getCodigo());
            elemento(xml, "subtotal", factura.getSubtotal().toPlainString());
            elemento(xml, "descuento", factura.getDescuento().toPlainString());
            elemento(xml, "porcentajeIva", hotel.getPorcentajeIva().toPlainString());
            elemento(xml, "iva", factura.getIva().toPlainString());
            elemento(xml, "total", factura.getTotal().toPlainString());
            xml.writeEndElement();
            xml.close();
        } catch (XMLStreamException e) {
            // Sin la causa: su mensaje podría incluir datos del cliente (RNF-07).
            throw new IllegalStateException("No se pudo generar el XML de la factura");
        }
        return texto.toString();
    }

    private static String contenido(NotaCredito nota) {
        Factura factura = nota.getFactura();
        ParametroHotel hotel = factura.getReserva().getParametro();
        StringWriter texto = new StringWriter();
        try {
            XMLStreamWriter xml = XMLOutputFactory.newInstance().createXMLStreamWriter(texto);
            xml.writeStartElement("notaCredito");
            elemento(xml, "aviso", AVISO);
            elemento(xml, "emisor", hotel.getNombreHotel());
            elemento(xml, "ruc", hotel.getRuc());
            // En la zona del hotel: PostgreSQL no conserva la zona con la que se guardó.
            elemento(xml, "fechaEmision", nota.getFechaEmision().atZoneSameInstant(ZONA_HOTEL)
                    .format(DateTimeFormatter.ISO_OFFSET_DATE_TIME));
            elemento(xml, "facturaAnulada", factura.getNumero());
            elemento(xml, "autorizacionFactura", factura.getNumeroAutorizacion());
            comprador(xml, factura.getCliente());
            elemento(xml, "motivo", nota.getMotivo());
            elemento(xml, "subtotal", factura.getSubtotal().toPlainString());
            elemento(xml, "iva", factura.getIva().toPlainString());
            elemento(xml, "total", factura.getTotal().toPlainString());
            xml.writeEndElement();
            xml.close();
        } catch (XMLStreamException e) {
            // Sin la causa: su mensaje podría incluir datos del cliente (RNF-07).
            throw new IllegalStateException("No se pudo generar el XML de la nota de crédito");
        }
        return texto.toString();
    }

    /** @param cliente nulo si es a consumidor final */
    private static void comprador(XMLStreamWriter xml, Cliente cliente) throws XMLStreamException {
        if (cliente == null) {
            elemento(xml, "comprador", "CONSUMIDOR FINAL");
        } else {
            elemento(xml, "comprador", cliente.getNombresRazonSocial());
            elemento(xml, "tipoIdentificacion", cliente.getTipoIdentificacion().name());
            elemento(xml, "identificacion", cliente.getIdentificacion());
        }
    }

    /** Escapa el valor y quita los caracteres de control, que XML no admite. */
    private static void elemento(XMLStreamWriter xml, String nombre, String valor) throws XMLStreamException {
        xml.writeStartElement(nombre);
        xml.writeCharacters(valor.replaceAll("\\p{Cntrl}", " "));
        xml.writeEndElement();
    }

    private static String resumen(String contenido) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(contenido.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
