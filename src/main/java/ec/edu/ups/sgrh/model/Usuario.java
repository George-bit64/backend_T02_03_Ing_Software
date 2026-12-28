package ec.edu.ups.sgrh.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.DynamicUpdate;

import java.util.UUID;

/**
 * Usuario interno del sistema (RF-01). {@code claveHash} guarda solo el hash BCrypt (RNF-04)
 * y nunca se incluye en {@link #toString()} ni en las respuestas.
 * <p>
 * {@link DynamicUpdate} guarda solo las columnas cambiadas: si no, un inicio de sesión o un desbloqueo
 * simultáneo reescribiría {@code activo} y {@code perfil} con valores viejos (A-05, A-07).
 */
@Entity
@DynamicUpdate
@Table(name = "usuario")
public class Usuario {

    /** Intentos fallidos tras los cuales la cuenta queda bloqueada (RNF-04). */
    public static final int MAX_INTENTOS_FALLIDOS = 5;

    /**
     * Id del usuario técnico inactivo {@code sistema} (P-10), sembrado en V1. Firma las acciones
     * automáticas en la bitácora y no se puede modificar por la API.
     */
    public static final UUID ID_SISTEMA = UUID.fromString("00000000-0000-0000-0000-000000000002");

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "nombres", nullable = false, length = 150)
    private String nombres;

    @Column(name = "cedula", nullable = false, unique = true, length = 10)
    private String cedula;

    @Column(name = "correo", nullable = false, length = 150)
    private String correo;

    @Column(name = "usuario", nullable = false, unique = true, length = 50)
    private String usuario;

    @Column(name = "clave_hash", nullable = false, length = 100)
    private String claveHash;

    @Enumerated(EnumType.STRING)
    @Column(name = "perfil", nullable = false, length = 20)
    private Perfil perfil;

    @Column(name = "activo", nullable = false)
    private boolean activo = true;

    @Column(name = "intentos_fallidos", nullable = false)
    private int intentosFallidos;

    public boolean isSistema() {
        return ID_SISTEMA.equals(id);
    }

    /** La cuenta está bloqueada cuando alcanzó el máximo de intentos fallidos. */
    public boolean isBloqueado() {
        return intentosFallidos >= MAX_INTENTOS_FALLIDOS;
    }

    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    public String getNombres() {
        return nombres;
    }

    public void setNombres(String nombres) {
        this.nombres = nombres;
    }

    public String getCedula() {
        return cedula;
    }

    public void setCedula(String cedula) {
        this.cedula = cedula;
    }

    public String getCorreo() {
        return correo;
    }

    public void setCorreo(String correo) {
        this.correo = correo;
    }

    public String getUsuario() {
        return usuario;
    }

    public void setUsuario(String usuario) {
        this.usuario = usuario;
    }

    public String getClaveHash() {
        return claveHash;
    }

    public void setClaveHash(String claveHash) {
        this.claveHash = claveHash;
    }

    public Perfil getPerfil() {
        return perfil;
    }

    public void setPerfil(Perfil perfil) {
        this.perfil = perfil;
    }

    public boolean isActivo() {
        return activo;
    }

    public void setActivo(boolean activo) {
        this.activo = activo;
    }

    public int getIntentosFallidos() {
        return intentosFallidos;
    }

    public void setIntentosFallidos(int intentosFallidos) {
        this.intentosFallidos = intentosFallidos;
    }

    /** Sin datos personales ni {@code claveHash} (RNF-04, RNF-07). */
    @Override
    public String toString() {
        return "Usuario{id=" + id + ", perfil=" + perfil + ", activo=" + activo + "}";
    }
}
