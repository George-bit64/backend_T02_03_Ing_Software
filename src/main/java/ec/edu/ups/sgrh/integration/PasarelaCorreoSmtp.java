package ec.edu.ups.sgrh.integration;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailPreparationException;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.Properties;

/**
 * Envía por SMTP con STARTTLS obligatorio (IE-04): si el servidor no lo ofrece, no se envía nada.
 * Sin servidor configurado la aplicación arranca igual y cada envío falla.
 */
@Component
public class PasarelaCorreoSmtp implements PasarelaCorreo {

    private static final Logger LOG = LoggerFactory.getLogger(PasarelaCorreoSmtp.class);
    /** Límite para conectar, para leer cada respuesta y para escribir. */
    private static final String ESPERA_MS = "5000";

    private final String servidor;
    private final String remitente;
    private final JavaMailSenderImpl smtp = new JavaMailSenderImpl();

    public PasarelaCorreoSmtp(@Value("${sgrh.smtp.servidor:}") String servidor,
                              @Value("${sgrh.smtp.puerto:587}") int puerto,
                              @Value("${sgrh.smtp.usuario:}") String usuario,
                              @Value("${sgrh.smtp.clave:}") String clave,
                              @Value("${sgrh.smtp.remitente:}") String remitente,
                              @Value("${sgrh.smtp.starttls:true}") boolean starttls) {
        this.servidor = servidor;
        this.remitente = remitente;
        smtp.setHost(servidor);
        smtp.setPort(puerto);
        smtp.setDefaultEncoding(StandardCharsets.UTF_8.name());
        Properties propiedades = smtp.getJavaMailProperties();
        propiedades.setProperty("mail.smtp.starttls.enable", String.valueOf(starttls));
        propiedades.setProperty("mail.smtp.starttls.required", String.valueOf(starttls));
        propiedades.setProperty("mail.smtp.ssl.checkserveridentity", "true");
        propiedades.setProperty("mail.smtp.connectiontimeout", ESPERA_MS);
        propiedades.setProperty("mail.smtp.timeout", ESPERA_MS);
        propiedades.setProperty("mail.smtp.writetimeout", ESPERA_MS);
        if (!usuario.isBlank()) {
            propiedades.setProperty("mail.smtp.auth", "true");
            smtp.setUsername(usuario);
            smtp.setPassword(clave);
        }
        if (!configurada()) {
            LOG.warn("Correo sin configurar: las confirmaciones de reserva no se enviarán (SGRH_SMTP_*)");
        } else if (!starttls) {
            LOG.warn("Correo sin cifrar (SGRH_SMTP_STARTTLS=false): úselo solo en pruebas locales");
        }
    }

    @Override
    public void enviar(MensajeCorreo mensaje) {
        if (!configurada()) {
            throw new CorreoNoConfiguradoException();
        }
        MimeMessage correo = smtp.createMimeMessage();
        try {
            MimeMessageHelper datos = new MimeMessageHelper(correo, StandardCharsets.UTF_8.name());
            datos.setFrom(remitente);
            datos.setTo(mensaje.destinatario());
            datos.setSubject(mensaje.asunto());
            datos.setText(mensaje.texto());
        } catch (MessagingException e) {
            throw new MailPreparationException(e);
        }
        smtp.send(correo);
    }

    private boolean configurada() {
        return !servidor.isBlank() && !remitente.isBlank();
    }
}
