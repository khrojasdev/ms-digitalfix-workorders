package cl.duoc.digitalfix.workorders.streaming;

import cl.duoc.digitalfix.workorders.config.PropiedadesKafka;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.errors.TimeoutException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** El productor sin brokers: KafkaTemplate simulado. */
class KafkaActividadOrdenPublisherTest {

    @SuppressWarnings("unchecked")
    private final KafkaTemplate<String, ActividadOrdenEvento> kafka = mock(KafkaTemplate.class);
    private final KafkaActividadOrdenPublisher publisher =
            new KafkaActividadOrdenPublisher(kafka, new PropiedadesKafka(true, null));

    @AfterEach
    void limpiar() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    private static ActividadOrdenEvento evento(String tipo) {
        return new ActividadOrdenEvento(ActividadOrdenEvento.VERSION_ACTUAL, "ev-1", tipo, 42L, 9L, 3L,
                "EN_DESPLAZAMIENTO", tipo, null, "Ana", "oid-ana", "Ana", "Pinchazo",
                LocalDateTime.now(), Instant.now(), "corr-123", "oid-cliente");
    }

    @SuppressWarnings("unchecked")
    private ArgumentCaptor<ProducerRecord<String, ActividadOrdenEvento>> captor() {
        return ArgumentCaptor.forClass(ProducerRecord.class);
    }

    @Test
    void publicaEnElTopicoConLaOrdenComoClaveYLaCorrelacionEnCabecera() {
        when(kafka.send(any(ProducerRecord.class))).thenReturn(new CompletableFuture<SendResult<String, ActividadOrdenEvento>>());

        publisher.publicar(evento("POR_REASIGNAR"));

        ArgumentCaptor<ProducerRecord<String, ActividadOrdenEvento>> enviado = captor();
        verify(kafka).send(enviado.capture());
        ProducerRecord<String, ActividadOrdenEvento> registro = enviado.getValue();
        assertThat(registro.topic()).isEqualTo("digitalfix.ordenes.actividad");
        assertThat(registro.key()).isEqualTo("42");
        assertThat(registro.value().tipo()).isEqualTo("POR_REASIGNAR");
        assertThat(new String(registro.headers().lastHeader(KafkaActividadOrdenPublisher.CABECERA_CORRELACION).value(),
                StandardCharsets.UTF_8)).isEqualTo("corr-123");
    }

    @Test
    void conTransaccionAbiertaEsperaAlCommit() {
        when(kafka.send(any(ProducerRecord.class))).thenReturn(new CompletableFuture<SendResult<String, ActividadOrdenEvento>>());
        TransactionSynchronizationManager.initSynchronization();

        publisher.publicar(evento("ASIGNADA"));
        verify(kafka, never()).send(any(ProducerRecord.class));

        TransactionSynchronizationManager.getSynchronizations().forEach(TransactionSynchronization::afterCommit);
        verify(kafka).send(any(ProducerRecord.class));
    }

    @Test
    void siLaTransaccionSeRevierteNoPublica() {
        TransactionSynchronizationManager.initSynchronization();

        publisher.publicar(evento("ASIGNADA"));
        TransactionSynchronizationManager.getSynchronizations()
                .forEach(s -> s.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK));

        verify(kafka, never()).send(any(ProducerRecord.class));
    }

    @Test
    void unKafkaCaidoNoRompeLaPeticion() {
        when(kafka.send(any(ProducerRecord.class))).thenThrow(new TimeoutException("sin metadatos del cluster"));
        assertThatCode(() -> publisher.publicar(evento("CERRADA"))).doesNotThrowAnyException();

        CompletableFuture<SendResult<String, ActividadOrdenEvento>> fallido = new CompletableFuture<>();
        fallido.completeExceptionally(new TimeoutException("broker no responde"));
        when(kafka.send(any(ProducerRecord.class))).thenReturn(fallido);
        assertThatCode(() -> publisher.publicar(evento("CERRADA"))).doesNotThrowAnyException();
    }
}
