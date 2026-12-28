package ec.edu.ups.sgrh.response;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.UUID;

@Schema(description = "Cliente del hotel")
public record ClienteResponse(
        @Schema(example = "5d2f8b10-6c3e-4a7d-9b41-0e8c7a6f5d21") UUID id,
        @Schema(example = "CEDULA") String tipoIdentificacion,
        @Schema(example = "0102030400") String identificacion,
        @Schema(example = "Ana Prueba Ejemplo") String nombresRazonSocial,
        @Schema(example = "Ecuatoriana") String nacionalidad,
        @Schema(example = "0990000000") String telefono,
        @Schema(example = "ana.prueba@example.com") String correo,
        @Schema(example = "Calle Ficticia 123, Cuenca") String direccion,
        @Schema(example = "true") boolean consentimiento) {

    /** Sin datos personales (RNF-07). */
    @Override
    public String toString() {
        return "ClienteResponse{id=" + id + "}";
    }
}
