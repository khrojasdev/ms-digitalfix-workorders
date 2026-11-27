package cl.duoc.digitalfix.workorders.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Nombres y parámetros de los tópicos, centralizados en application.yml bajo
 * digitalfix.kafka. El código no escribe ningún nombre de tópico a mano.
 */
@ConfigurationProperties(prefix = "digitalfix.kafka")
public record PropiedadesKafka(Boolean habilitado, Topicos topicos) {

    public PropiedadesKafka {
        habilitado = habilitado == null || habilitado;
        topicos = topicos == null ? new Topicos(null) : topicos;
    }

    public record Topicos(Topico actividad) {
        public Topicos {
            actividad = actividad == null
                    ? new Topico("digitalfix.ordenes.actividad", 3, (short) 3, 604_800_000L, 2)
                    : actividad;
        }
    }

    /**
     * @param retencionMs cuánto se conserva un evento (7 días por defecto)
     * @param minReplicasSincronizadas con acks=all, cuántas réplicas deben
     *        confirmar una escritura (2 de 3: tolera la caída de un broker)
     */
    public record Topico(String nombre, int particiones, short replicas, long retencionMs, int minReplicasSincronizadas) {
    }
}
