package cl.duoc.digitalfix.workorders.config;

import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.common.config.TopicConfig;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

/**
 * Infraestructura de streaming de workorders, separada de la lógica.
 *
 * El cliente (bootstrap servers, serializers, acks, idempotencia) se configura
 * en application.yml bajo spring.kafka. Aquí se declara el tópico que este
 * servicio produce: KafkaAdmin lo crea al arrancar si no existe, con las
 * mismas particiones, réplicas y retención que el script de infraestructura
 * (digitalfix-infra/compose/kafka/crear-topicos.sh). Declararlo dos veces es
 * idempotente.
 */
@Configuration
@EnableConfigurationProperties(PropiedadesKafka.class)
@ConditionalOnProperty(prefix = "digitalfix.kafka", name = "habilitado", havingValue = "true", matchIfMissing = true)
public class KafkaConfig {

    @Bean
    public NewTopic topicoActividad(PropiedadesKafka propiedades) {
        PropiedadesKafka.Topico t = propiedades.topicos().actividad();
        return TopicBuilder.name(t.nombre())
                .partitions(t.particiones())
                .replicas(t.replicas())
                .config(TopicConfig.CLEANUP_POLICY_CONFIG, TopicConfig.CLEANUP_POLICY_DELETE)
                .config(TopicConfig.RETENTION_MS_CONFIG, String.valueOf(t.retencionMs()))
                .config(TopicConfig.MIN_IN_SYNC_REPLICAS_CONFIG, String.valueOf(t.minReplicasSincronizadas()))
                .build();
    }
}
