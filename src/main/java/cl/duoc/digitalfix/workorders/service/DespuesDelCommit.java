package cl.duoc.digitalfix.workorders.service;

import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Ejecuta una accion recien cuando la transaccion en curso se confirma.
 *
 * La actividad que va a Kafka cuenta algo que ya paso en la base. Si se
 * publicara antes del commit y la transaccion fallara despues, el panel en
 * vivo mostraria un cambio que nunca existio. Publicando en afterCommit, un
 * rollback no deja eventos huerfanos.
 *
 * RabbitMQ no usa esto a proposito: sus eventos disparan tareas obligatorias
 * (auditar, descontar stock, avisar) y se publican dentro de la transaccion;
 * si RabbitMQ no responde, la transaccion se revierte y el usuario reintenta,
 * en vez de quedar una orden guardada sin su evento.
 *
 * Sin transaccion activa (por ejemplo en una prueba unitaria) la accion corre
 * de inmediato.
 */
public final class DespuesDelCommit {

    private DespuesDelCommit() {
    }

    public static void ejecutar(Runnable accion) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    accion.run();
                }
            });
        } else {
            accion.run();
        }
    }
}
