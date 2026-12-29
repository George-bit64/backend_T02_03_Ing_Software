package ec.edu.ups.sgrh.integration;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.mail.MailException;
import org.springframework.mail.MailPreparationException;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Adaptador SMTP contra un servidor mínimo que no ofrece STARTTLS. */
class PasarelaCorreoSmtpTest {

    private static final MensajeCorreo MENSAJE =
            new MensajeCorreo("ana.prueba@example.com", "Asunto", "Texto de prueba");

    /** Acepta una conexión y guarda las líneas que recibe. */
    private static final class ServidorSmtp implements AutoCloseable {

        private final ServerSocket socket = new ServerSocket(0, 1, InetAddress.getLoopbackAddress());
        private final List<String> lineas = new CopyOnWriteArrayList<>();
        private final boolean responde;

        ServidorSmtp(boolean responde) throws IOException {
            this.responde = responde;
            Thread hilo = new Thread(this::atender);
            hilo.setDaemon(true);
            hilo.start();
        }

        private void atender() {
            try (Socket cliente = socket.accept();
                 BufferedReader entrada = new BufferedReader(
                         new InputStreamReader(cliente.getInputStream(), StandardCharsets.UTF_8))) {
                OutputStream salida = cliente.getOutputStream();
                if (responde) {
                    escribir(salida, "220 prueba");
                }
                boolean enDatos = false;
                for (String linea = entrada.readLine(); linea != null; linea = entrada.readLine()) {
                    lineas.add(linea);
                    if (enDatos && !linea.equals(".")) {
                        continue;
                    }
                    enDatos = linea.equals("DATA");
                    escribir(salida, enDatos ? "354 siga" : linea.equals("QUIT") ? "221 adios"
                            : linea.startsWith("EHLO") ? "250-prueba\r\n250 AUTH PLAIN"
                            : linea.startsWith("AUTH") ? "235 ok" : "250 ok");
                }
            } catch (IOException e) {
                // La prueba cerró la conexión.
            }
        }

        private static void escribir(OutputStream salida, String linea) throws IOException {
            salida.write((linea + "\r\n").getBytes(StandardCharsets.UTF_8));
            salida.flush();
        }

        PasarelaCorreo pasarela(boolean starttls) {
            return new PasarelaCorreoSmtp("127.0.0.1", socket.getLocalPort(), "", "", "hotel@example.com", starttls);
        }

        @Override
        public void close() throws IOException {
            socket.close();
        }
    }

    @Test
    void entregaElMensajeAlServidor() throws IOException {
        try (ServidorSmtp servidor = new ServidorSmtp(true)) {
            servidor.pasarela(false).enviar(MENSAJE);
            assertTrue(servidor.lineas.contains("RCPT TO:<ana.prueba@example.com>"), servidor.lineas::toString);
            assertTrue(servidor.lineas.contains("From: hotel@example.com"), servidor.lineas::toString);
            assertTrue(servidor.lineas.contains("Texto de prueba"), servidor.lineas::toString);
        }
    }

    /** IE-04: sin TLS no sale ni la dirección del cliente. */
    @Test
    void siElServidorNoOfreceStarttlsNoEnviaNada() throws IOException {
        try (ServidorSmtp servidor = new ServidorSmtp(true)) {
            PasarelaCorreo pasarela = servidor.pasarela(true);
            assertThrows(MailException.class, () -> pasarela.enviar(MENSAJE));
            assertFalse(servidor.lineas.stream().anyMatch(l -> l.startsWith("MAIL") || l.contains("ana.prueba")),
                    servidor.lineas::toString);
        }
    }

    @Test
    @Timeout(20)
    void unServidorQueNoRespondeNoDetieneElEnvio() throws IOException {
        try (ServidorSmtp servidor = new ServidorSmtp(false)) {
            PasarelaCorreo pasarela = servidor.pasarela(false);
            assertThrows(MailException.class, () -> pasarela.enviar(MENSAJE));
        }
    }

    @Test
    void sinServidorOSinRemitenteElEnvioFalla() {
        for (PasarelaCorreo pasarela : List.of(
                new PasarelaCorreoSmtp("", 587, "", "", "hotel@example.com", true),
                new PasarelaCorreoSmtp("127.0.0.1", 587, "", "", "", true))) {
            assertThrows(CorreoNoConfiguradoException.class, () -> pasarela.enviar(MENSAJE));
        }
    }

    @Test
    void conUsuarioYClaveSeAutenticaAntesDeEnviar() throws IOException {
        try (ServidorSmtp servidor = new ServidorSmtp(true)) {
            new PasarelaCorreoSmtp("127.0.0.1", servidor.socket.getLocalPort(), "hotel", "clave-smtp",
                    "hotel@example.com", false).enviar(MENSAJE);
            // Tras el EHLO; PLAIN es "identidad, usuario y clave", separados por un carácter nulo.
            assertThat(servidor.lineas.get(1)).startsWith("AUTH PLAIN ");
            byte[] credenciales = Base64.getDecoder().decode(servidor.lineas.get(1).substring("AUTH PLAIN ".length()));
            assertThat(new String(credenciales, StandardCharsets.UTF_8)).endsWith("\0hotel\0clave-smtp");
            assertThat(servidor.lineas).containsSubsequence("MAIL FROM:<hotel@example.com>",
                    "RCPT TO:<ana.prueba@example.com>", "Texto de prueba");
        }
    }

    @Test
    void sinUsuarioNoIntentaAutenticarse() throws IOException {
        try (ServidorSmtp servidor = new ServidorSmtp(true)) {
            servidor.pasarela(false).enviar(MENSAJE);
            assertThat(servidor.lineas).contains("MAIL FROM:<hotel@example.com>")
                    .noneMatch(linea -> linea.startsWith("AUTH"));
        }
    }

    /** Falla al preparar el mensaje: no llega a conectarse. */
    @Test
    void unaDireccionMalEscritaFallaSinConectarse() throws IOException {
        try (ServidorSmtp servidor = new ServidorSmtp(true)) {
            PasarelaCorreo pasarela = servidor.pasarela(false);
            assertThatExceptionOfType(MailPreparationException.class)
                    .isThrownBy(() -> pasarela.enviar(new MensajeCorreo("ana@@example.com", "Asunto", "Texto")));
            assertThat(servidor.lineas).isEmpty();
        }
    }
}
