package cl.duoc.digitalfix.workorders.domain;

import org.junit.jupiter.api.Test;

import static cl.duoc.digitalfix.workorders.domain.EstadoOrden.*;
import static org.assertj.core.api.Assertions.assertThat;

class EstadoOrdenTest {

    @Test
    void sigueElCicloDelCaso() {
        assertThat(ASIGNADA.puedePasarA(EN_DESPLAZAMIENTO)).isTrue();
        assertThat(EN_DESPLAZAMIENTO.puedePasarA(EN_EJECUCION)).isTrue();
        assertThat(EN_EJECUCION.puedePasarA(CERRADA)).isTrue();
    }

    @Test
    void noSeSaltanEtapas() {
        assertThat(CREADA.puedePasarA(EN_EJECUCION)).isFalse();
        assertThat(CREADA.puedePasarA(CERRADA)).isFalse();
        assertThat(ASIGNADA.puedePasarA(CERRADA)).isFalse();
    }

    @Test
    void asignadaNoEsUnCambioDeEstadoSuelto() {
        assertThat(CREADA.puedePasarA(ASIGNADA)).isFalse();
        assertThat(CREADA.admiteAsignacion()).isTrue();
        assertThat(ASIGNADA.admiteAsignacion()).isTrue();
        // Se reasigna tambien en transito; con el tecnico trabajando, no.
        assertThat(EN_DESPLAZAMIENTO.admiteAsignacion()).isTrue();
        assertThat(EN_EJECUCION.admiteAsignacion()).isFalse();
        assertThat(POR_REASIGNAR.admiteAsignacion()).isTrue();
    }

    @Test
    void elTecnicoLiberaMientrasTengaLaOrdenACargo() {
        assertThat(ASIGNADA.admiteLiberacion()).isTrue();
        assertThat(EN_DESPLAZAMIENTO.admiteLiberacion()).isTrue();
        assertThat(EN_EJECUCION.admiteLiberacion()).isTrue();
        assertThat(CREADA.admiteLiberacion()).isFalse();
        assertThat(POR_REASIGNAR.admiteLiberacion()).isFalse();
        assertThat(POR_REASIGNAR.siguientes()).containsExactly(CANCELADA);
    }

    @Test
    void elClienteCancelaSoloAntesDeQueElTecnicoSalga() {
        assertThat(CREADA.admiteCancelacionDelCliente()).isTrue();
        assertThat(ASIGNADA.admiteCancelacionDelCliente()).isTrue();
        assertThat(POR_REASIGNAR.admiteCancelacionDelCliente()).isTrue();
        assertThat(EN_DESPLAZAMIENTO.admiteCancelacionDelCliente()).isFalse();
        assertThat(EN_EJECUCION.admiteCancelacionDelCliente()).isFalse();
    }

    @Test
    void elTecnicoCancelaPorEmergenciaMientrasTengaLaOrdenACargo() {
        assertThat(ASIGNADA.admiteCancelacionDelTecnico()).isTrue();
        assertThat(EN_DESPLAZAMIENTO.admiteCancelacionDelTecnico()).isTrue();
        assertThat(EN_EJECUCION.admiteCancelacionDelTecnico()).isTrue();
        assertThat(CREADA.admiteCancelacionDelTecnico()).isFalse();
        assertThat(POR_REASIGNAR.admiteCancelacionDelTecnico()).isFalse();
        // Una emergencia en terreno cancela tambien el trabajo ya empezado.
        assertThat(EN_EJECUCION.puedePasarA(CANCELADA)).isTrue();
    }

    @Test
    void cerradaYCanceladaSonFinales() {
        assertThat(CERRADA.siguientes()).isEmpty();
        assertThat(CANCELADA.siguientes()).isEmpty();
        assertThat(CERRADA.puedePasarA(CANCELADA)).isFalse();
    }

    @Test
    void interpretaElTextoDelCliente() {
        assertThat(desdeTexto("EN_EJECUCIÓN")).isEqualTo(EN_EJECUCION);
        assertThat(desdeTexto("en desplazamiento")).isEqualTo(EN_DESPLAZAMIENTO);
        assertThat(desdeTexto("INICIADA")).isEqualTo(EN_EJECUCION);
        assertThat(desdeTexto("cerrada")).isEqualTo(CERRADA);
        assertThat(desdeTexto("PERDIDA")).isNull();
        assertThat(desdeTexto(" ")).isNull();
    }
}
