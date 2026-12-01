package cl.duoc.digitalfix.workorders.domain;

import java.text.Normalizer;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;

/**
 * Ciclo de vida de una orden segun el caso DigitalFix:
 *
 * <pre>
 * CREADA -> ASIGNADA -> EN_DESPLAZAMIENTO -> EN_EJECUCION -> CERRADA
 *    \          \               \                \
 *     +----------+---------------+----------------+--> CANCELADA
 *
 * ASIGNADA / EN_DESPLAZAMIENTO / EN_EJECUCION --(el tecnico no puede seguir)--> POR_REASIGNAR
 * POR_REASIGNAR --(se asigna otro tecnico)--> ASIGNADA
 * </pre>
 *
 * ASIGNADA solo se alcanza asignando un tecnico (PUT /{id}/asignacion) y
 * POR_REASIGNAR solo liberando la orden (PUT /{id}/liberacion, con motivo);
 * ninguno de los dos es un cambio de estado suelto. CERRADA y CANCELADA son
 * finales.
 */
public enum EstadoOrden {
    CREADA,
    ASIGNADA,
    EN_DESPLAZAMIENTO,
    EN_EJECUCION,
    CERRADA,
    CANCELADA,
    /** El tecnico no pudo seguir (vehiculo, salud, falta de repuestos...): espera otro tecnico. */
    POR_REASIGNAR;

    /** Estados a los que se puede pasar con un cambio de estado (sin contar la asignacion). */
    public Set<EstadoOrden> siguientes() {
        return switch (this) {
            case CREADA -> EnumSet.of(CANCELADA);
            case ASIGNADA -> EnumSet.of(EN_DESPLAZAMIENTO, CANCELADA, POR_REASIGNAR);
            case EN_DESPLAZAMIENTO -> EnumSet.of(EN_EJECUCION, CANCELADA, POR_REASIGNAR);
            // CANCELADA tambien con el trabajo empezado: una emergencia en
            // terreno (el tecnico, con motivo) o la decision del supervisor.
            case EN_EJECUCION -> EnumSet.of(CERRADA, POR_REASIGNAR, CANCELADA);
            case POR_REASIGNAR -> EnumSet.of(CANCELADA);
            case CERRADA, CANCELADA -> EnumSet.noneOf(EstadoOrden.class);
        };
    }

    public boolean puedePasarA(EstadoOrden destino) {
        return siguientes().contains(destino);
    }

    public boolean esFinal() {
        return this == CERRADA || this == CANCELADA;
    }

    /**
     * Se asigna o reasigna tecnico mientras nadie este trabajando en la orden:
     * creada, asignada, en camino (el supervisor cambia al tecnico en transito)
     * o liberada por el tecnico anterior.
     */
    public boolean admiteAsignacion() {
        return this == CREADA || this == ASIGNADA || this == EN_DESPLAZAMIENTO || this == POR_REASIGNAR;
    }

    /** Hay un tecnico a cargo: asignada, en camino o trabajando. */
    public boolean tieneTecnicoActivo() {
        return this == ASIGNADA || this == EN_DESPLAZAMIENTO || this == EN_EJECUCION;
    }

    /** El tecnico puede liberarla (no puede seguir) mientras la tenga a cargo. */
    public boolean admiteLiberacion() {
        return tieneTecnicoActivo();
    }

    /**
     * El tecnico a cargo puede cancelar la orden por una emergencia en terreno
     * (siempre con motivo). Si solo el no puede seguir, lo correcto es liberar
     * la orden para que la tome otro; cancelar deja al cliente sin el servicio.
     */
    public boolean admiteCancelacionDelTecnico() {
        return tieneTecnicoActivo();
    }

    /** El cliente puede cancelar su orden mientras el tecnico no haya salido a terreno. */
    public boolean admiteCancelacionDelCliente() {
        return this == CREADA || this == ASIGNADA || this == POR_REASIGNAR;
    }

    /**
     * Interpreta el estado que manda el cliente. Acepta mayusculas o minusculas,
     * con o sin tilde ("EN_EJECUCIÓN") y con espacios en vez de guion bajo.
     * INICIADA es el nombre anterior de EN_EJECUCION y se sigue aceptando.
     *
     * @return el estado, o null si el texto no corresponde a ninguno
     */
    public static EstadoOrden desdeTexto(String texto) {
        if (texto == null || texto.isBlank()) {
            return null;
        }
        String limpio = Normalizer.normalize(texto.trim(), Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .replace(' ', '_')
                .replace('-', '_')
                .toUpperCase(Locale.ROOT);
        if (limpio.equals("INICIADA")) {
            return EN_EJECUCION;
        }
        for (EstadoOrden estado : values()) {
            if (estado.name().equals(limpio)) {
                return estado;
            }
        }
        return null;
    }
}
