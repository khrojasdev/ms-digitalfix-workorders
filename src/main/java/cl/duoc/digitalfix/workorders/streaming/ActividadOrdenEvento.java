package cl.duoc.digitalfix.workorders.streaming;

import cl.duoc.digitalfix.workorders.web.dto.OrdenEventoDto;

import java.time.Instant;
import java.time.LocalDateTime;

/**
 * Evento del tópico Kafka digitalfix.ordenes.actividad: un hecho del ciclo de
 * vida de una orden (creada, asignada, en camino, liberada, cerrada...).
 *
 * Por qué cada campo:
 * - version: versión del esquema. Un consumidor puede rechazar (o adaptar) un
 *   evento de una versión que no conoce sin romperse.
 * - eventoId: identificador único; los consumidores lo usan para no procesar
 *   dos veces el mismo hecho (Kafka entrega "al menos una vez").
 * - tipo, estadoAnterior, estadoNuevo: qué pasó y desde dónde. Con
 *   estadoAnterior se distingue una asignación de una reasignación.
 * - ordenId: también es la clave del mensaje, así todos los eventos de una
 *   orden caen en la misma partición y se leen en orden.
 * - empresaId: cada empresa ve solo sus métricas y alertas.
 * - servicioId, tecnicoId, tecnicoNombre: para métricas por servicio y por
 *   técnico sin consultar a workorders.
 * - autorId, autorNombre, nota: quién hizo el cambio y su comentario (o el
 *   motivo, si el técnico liberó la orden).
 * - ordenCreadaEn: hora de creación de la orden; con ella report mide cuánto
 *   lleva esperando y detecta atrasos (SLA) sin otra consulta.
 * - ocurridoEn: hora del hecho, en UTC.
 * - correlacionId: para seguir la acción del usuario por todos los servicios.
 * - creadorId: el cliente dueño de la orden; el BFF lo usa para mostrarle en
 *   vivo solo sus propias órdenes.
 */
public record ActividadOrdenEvento(
        int version,
        String eventoId,
        String tipo,
        Long ordenId,
        Long empresaId,
        Long servicioId,
        String estadoAnterior,
        String estadoNuevo,
        Long tecnicoId,
        String tecnicoNombre,
        String autorId,
        String autorNombre,
        String nota,
        LocalDateTime ordenCreadaEn,
        Instant ocurridoEn,
        String correlacionId,
        String creadorId
) {
    public static final int VERSION_ACTUAL = 1;

    /** Arma el evento de streaming a partir del mismo hecho que viaja por RabbitMQ. */
    public static ActividadOrdenEvento desde(OrdenEventoDto e, String autorNombre, LocalDateTime ordenCreadaEn) {
        return new ActividadOrdenEvento(
                VERSION_ACTUAL,
                e.eventKey(),
                e.tipoEvento(),
                e.ordenId(),
                e.empresaId(),
                e.servicioId(),
                e.estadoAnterior(),
                e.estadoNuevo(),
                e.tecnicoId(),
                e.tecnicoNombre(),
                e.autorId(),
                autorNombre,
                e.nota(),
                ordenCreadaEn,
                Instant.now(),
                e.correlacionId(),
                e.creadorId());
    }

    /** La clave del mensaje en Kafka. */
    public String clave() {
        return String.valueOf(ordenId);
    }
}
