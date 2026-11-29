package cl.duoc.digitalfix.workorders.streaming;

import cl.duoc.digitalfix.workorders.config.PropiedadesKafka;
import cl.duoc.digitalfix.workorders.service.DespuesDelCommit;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;

/**
 * Productor Kafka del tópico digitalfix.ordenes.actividad.
 *
 * - Clave = ordenId: los eventos de una misma orden van a la misma partición
 *   y se consumen en el orden en que ocurrieron.
 * - Se publica después del commit (ver DespuesDelCommit).
 * - El envío es asíncrono: si Kafka no está disponible, la orden igual se
 *   guarda y el error queda en el log con la orden y el tipo de evento. El
 *   streaming es analítica en vivo; las tareas obligatorias (auditar,
 *   descontar stock, avisar) siguen yendo por RabbitMQ.
 * - Confiabilidad del productor (application.yml): acks=all,
 *   enable.idempotence=true y reintentos acotados por delivery.timeout.ms.
 */
@Component
@ConditionalOnProperty(prefix = "digitalfix.kafka", name = "habilitado", havingValue = "true", matchIfMissing = true)
public class KafkaActividadOrdenPublisher implements ActividadOrdenPublisher {

    private static final Logger log = LoggerFactory.getLogger(KafkaActividadOrdenPublisher.class);
    static final String CABECERA_CORRELACION = "correlacion-id";

    private final KafkaTemplate<String, ActividadOrdenEvento> kafka;
    private final String topico;

    public KafkaActividadOrdenPublisher(KafkaTemplate<String, ActividadOrdenEvento> kafka, PropiedadesKafka propiedades) {
        this.kafka = kafka;
        this.topico = propiedades.topicos().actividad().nombre();
    }

    @Override
    public void publicar(ActividadOrdenEvento evento) {
        DespuesDelCommit.ejecutar(() -> enviar(evento));
    }

    void enviar(ActividadOrdenEvento evento) {
        ProducerRecord<String, ActividadOrdenEvento> registro = new ProducerRecord<>(topico, evento.clave(), evento);
        if (evento.correlacionId() != null) {
            registro.headers().add(CABECERA_CORRELACION, evento.correlacionId().getBytes(StandardCharsets.UTF_8));
        }
        try {
            kafka.send(registro).whenComplete((resultado, error) -> {
                if (error != null) {
                    log.error("[{}] no se publicó la actividad {} de la orden {}: {}",
                            topico, evento.tipo(), evento.ordenId(), error.getMessage());
                } else {
                    log.info("[{}] actividad {} de la orden {} -> partición {} offset {}",
                            topico, evento.tipo(), evento.ordenId(),
                            resultado.getRecordMetadata().partition(), resultado.getRecordMetadata().offset());
                }
            });
        } catch (RuntimeException e) {
            // send() puede fallar de inmediato (por ejemplo, sin metadatos del
            // cluster tras max.block.ms). No debe tumbar la petición del usuario.
            log.error("[{}] no se pudo enviar la actividad {} de la orden {}: {}",
                    topico, evento.tipo(), evento.ordenId(), e.getMessage());
        }
    }
}
