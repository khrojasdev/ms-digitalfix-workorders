package cl.duoc.digitalfix.workorders.streaming;

/**
 * Publica la actividad de las órdenes en el flujo de streaming (Kafka).
 *
 * La lógica de negocio solo conoce esta interfaz. Hay dos implementaciones:
 * la de Kafka, y una que no hace nada para entornos sin Kafka (pruebas,
 * desarrollo local), elegida con digitalfix.kafka.habilitado.
 */
public interface ActividadOrdenPublisher {

    void publicar(ActividadOrdenEvento evento);
}
