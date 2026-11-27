package cl.duoc.digitalfix.workorders.web;

import cl.duoc.digitalfix.workorders.error.AccesoDenegado;
import cl.duoc.digitalfix.workorders.error.Conflicto;
import cl.duoc.digitalfix.workorders.error.RecursoNoEncontrado;
import cl.duoc.digitalfix.workorders.error.SolicitudInvalida;
import cl.duoc.digitalfix.workorders.error.TransicionInvalida;
import cl.duoc.digitalfix.workorders.web.dto.RespuestaError;
import org.springframework.http.HttpStatus;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class ManejadorErrores {

    @ExceptionHandler(RecursoNoEncontrado.class)
    public ResponseEntity<RespuestaError> manejarNoEncontrado(RecursoNoEncontrado ex) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(RespuestaError.crear("RECURSO_NO_ENCONTRADO", ex.getMessage()));
    }

    @ExceptionHandler(AccesoDenegado.class)
    public ResponseEntity<RespuestaError> manejarAccesoDenegado(AccesoDenegado ex) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(RespuestaError.crear("ACCESO_DENEGADO", ex.getMessage()));
    }

    @ExceptionHandler(SolicitudInvalida.class)
    public ResponseEntity<RespuestaError> manejarSolicitudInvalida(SolicitudInvalida ex) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(RespuestaError.crear("SOLICITUD_INVALIDA", ex.getMessage()));
    }

    @ExceptionHandler(TransicionInvalida.class)
    public ResponseEntity<RespuestaError> manejarTransicionInvalida(TransicionInvalida ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(RespuestaError.crear("TRANSICION_INVALIDA", ex.getMessage()));
    }

    @ExceptionHandler(Conflicto.class)
    public ResponseEntity<RespuestaError> manejarConflicto(Conflicto ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(RespuestaError.crear("CONFLICTO", ex.getMessage()));
    }

    /**
     * Dos personas cambiaron la misma orden al mismo tiempo: la version de la
     * fila ya no es la que se leyo. La segunda escritura se rechaza para no
     * pisar a la primera.
     */
    @ExceptionHandler(ObjectOptimisticLockingFailureException.class)
    public ResponseEntity<RespuestaError> manejarConcurrencia(ObjectOptimisticLockingFailureException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(RespuestaError.crear("MODIFICADA_POR_OTRO",
                        "Otra persona modifico esta orden al mismo tiempo. Actualiza la pantalla y vuelve a intentarlo."));
    }

    // Atrapa los errores de validación (ej. @NotNull, @Size en los DTOs)
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<RespuestaError> manejarValidacion(MethodArgumentNotValidException ex) {
        String mensaje = ex.getBindingResult().getFieldErrors().get(0).getDefaultMessage();
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(RespuestaError.crear("DATOS_INVALIDOS", mensaje));
    }
}