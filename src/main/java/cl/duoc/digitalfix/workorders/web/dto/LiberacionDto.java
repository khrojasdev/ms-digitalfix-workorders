package cl.duoc.digitalfix.workorders.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Cuerpo de PUT /api/workorders/{id}/liberacion: el tecnico (o el supervisor)
 * informa que no puede seguir con la orden. El motivo es obligatorio porque
 * es lo que el supervisor necesita para decidir a quien reasignarla.
 */
public record LiberacionDto(
        @NotBlank(message = "Indica el motivo por el que no puedes seguir con la orden")
        @Size(min = 5, max = 500, message = "El motivo debe tener entre 5 y 500 caracteres")
        String motivo,

        Long version
) {
    public LiberacionDto(String motivo) {
        this(motivo, null);
    }
}
