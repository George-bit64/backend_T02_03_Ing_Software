package ec.edu.ups.sgrh.service;

import ec.edu.ups.sgrh.model.Cliente;
import ec.edu.ups.sgrh.model.Factura;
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

/**
 * XML simulado de una factura (P-09). No sigue la ficha técnica del SRI, no tiene clave de acceso y
 * su firma es solo un resumen SHA-256, sin certificado. El propio documento lo indica.
 */
final class ComprobanteXml {

    static final String AVISO = "DOCUMENTO SIMULADO: sin validez tributaria y sin firma electrónica real";

    private ComprobanteXml() {
    }

    static String generar(Factura factura) {
        String contenido = contenido(factura);
        return "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<comprobante simulado=\"true\">" + contenido
                + "<firmaSimulada algoritmo=\"SHA-256\">" + resumen(contenido) + "</firmaSimulada></comprobante>";
    }

    private static String contenido(Factura factura) {
        ParametroHotel hotel = factura.getReserva().getParametro();
        Cliente cliente = factura.getCliente();
        StringWriter texto = new StringWriter();
        try {
            XMLStreamWriter xml = XMLOutputFactory.newInstance().createXMLStreamWriter(texto);
            xml.writeStartElement("factura");
            elemento(xml, "aviso", AVISO);
            elemento(xml, "emisor", hotel.getNombreHotel());
            elemento(xml, "ruc", hotel.getRuc());
            elemento(xml, "numero", factura.getNumero());
            elemento(xml, "fechaEmision", factura.getFechaEmision().format(DateTimeFormatter.ISO_OFFSET_DATE_TIME));
            if (cliente == null) {
                elemento(xml, "comprador", "CONSUMIDOR FINAL");
            } else {
                elemento(xml, "comprador", cliente.getNombresRazonSocial());
                elemento(xml, "tipoIdentificacion", cliente.getTipoIdentificacion().name());
                elemento(xml, "identificacion", cliente.getIdentificacion());
            }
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
