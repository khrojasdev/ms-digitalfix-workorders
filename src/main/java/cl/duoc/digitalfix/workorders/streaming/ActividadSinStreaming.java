package cl.duoc.digitalfix.workorders.streaming;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Sin Kafka (digitalfix.kafka.habilitado=false): la actividad no se publica y
 * queda solo una línea de depuración. Lo usan las pruebas y el desarrollo
 * local sin brokers.
 */
@Component
@ConditionalOnProperty(prefix = "digitalfix.kafka", name = "habilitado", havingValue = "false")
public class ActividadSinStreaming implements ActividadOrdenPublisher {

    private static final Logger log = LoggerFactory.getLogger(ActividadSinStreaming.class);

    @Override
    public void publicar(ActividadOrdenEvento evento) {
        log.debug("Kafka deshabilitado: actividad {} de la orden {} no publicada.", evento.tipo(), evento.ordenId());
    }
}
