package cl.duoc.digitalfix.workorders.web;

import cl.duoc.digitalfix.workorders.service.OrdenEventoPublisher;
import cl.duoc.digitalfix.workorders.web.dto.OrdenEventoDto;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Casos borde del ciclo de una orden: el tecnico que no puede seguir, la
 * reasignacion en transito, el cliente que cancela, dos supervisores que
 * cambian la misma orden y el tecnico que no se puede desactivar con trabajo
 * a cargo.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class CasosBordeTest {

    private static final String EMPRESA = "9";

    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper json;
    @MockBean private OrdenEventoPublisher publisher;

    private ResultActions como(String oid, String roles, MockHttpServletRequestBuilder p) throws Exception {
        return mvc.perform(p.header("X-User-Oid", oid).header("X-Company-Id", EMPRESA).header("X-Roles", roles)
                .header("X-User-Email", oid + "@digitalfix.cl").header("X-User-Name", "Nombre+de+" + oid)
                .contentType(MediaType.APPLICATION_JSON));
    }

    private JsonNode cuerpo(ResultActions r) throws Exception {
        return json.readTree(r.andReturn().getResponse().getContentAsString());
    }

    private long nuevaOrden(String cliente) throws Exception {
        return cuerpo(como(cliente, "CLIENTE", post("/api/workorders")
                .content("{\"servicioId\": 3, \"comentarios\": \"Tablero con olor a quemado\"}"))
                .andExpect(status().isCreated())).get("id").asLong();
    }

    /** El tecnico entra una vez (se crea su ficha) y devuelve su id. */
    private long fichaDe(String tecnico) throws Exception {
        return cuerpo(como(tecnico, "TECNICO", get("/api/workorders/mias"))).get("tecnico").get("id").asLong();
    }

    private ResultActions asignar(long orden, long ficha) throws Exception {
        return como("oid-sup", "SUPERVISOR", put("/api/workorders/" + orden + "/asignacion")
                .content("{\"tecnicoId\":" + ficha + "}"));
    }

    private ResultActions marcar(String oid, String roles, long orden, String estado) throws Exception {
        return como(oid, roles, put("/api/workorders/" + orden + "/status").content("{\"status\":\"" + estado + "\"}"));
    }

    private OrdenEventoDto ultimoEvento() {
        ArgumentCaptor<OrdenEventoDto> captor = ArgumentCaptor.forClass(OrdenEventoDto.class);
        verify(publisher, atLeastOnce()).publicarEvento(captor.capture());
        List<OrdenEventoDto> todos = captor.getAllValues();
        return todos.get(todos.size() - 1);
    }

    @Test
    void elTecnicoEnTransitoLiberaLaOrdenYElSupervisorLaReasigna() throws Exception {
        long orden = nuevaOrden("oid-cli");
        long ana = fichaDe("oid-ana");
        long luis = fichaDe("oid-luis");
        asignar(orden, ana).andExpect(status().isOk());
        marcar("oid-ana", "TECNICO", orden, "EN_DESPLAZAMIENTO").andExpect(status().isOk());

        como("oid-ana", "TECNICO", put("/api/workorders/" + orden + "/liberacion")
                .content("{\"motivo\":\"Pinchazo en la ruta, no llego\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("POR_REASIGNAR"))
                .andExpect(jsonPath("$.tecnicoId").doesNotExist());

        OrdenEventoDto liberada = ultimoEvento();
        assertThat(liberada.tipoEvento()).isEqualTo("POR_REASIGNAR");
        assertThat(liberada.estadoAnterior()).isEqualTo("EN_DESPLAZAMIENTO");
        assertThat(liberada.tecnicoNombre()).isEqualTo("Nombre de oid-ana");
        assertThat(liberada.nota()).isEqualTo("Pinchazo en la ruta, no llego");

        // La orden ya no es de Ana: no aparece en sus ordenes ni la puede tocar.
        como("oid-ana", "TECNICO", get("/api/workorders/mias")).andExpect(jsonPath("$.ordenes.length()").value(0));
        marcar("oid-ana", "TECNICO", orden, "EN_EJECUCION").andExpect(status().isForbidden());

        // El supervisor la ve por reasignar y se la da a Luis, que sale de nuevo.
        como("oid-sup", "SUPERVISOR", get("/api/workorders").param("status", "POR_REASIGNAR"))
                .andExpect(jsonPath("$[0].id").value(orden));
        asignar(orden, luis).andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("ASIGNADA"));
        assertThat(ultimoEvento().estadoAnterior()).isEqualTo("POR_REASIGNAR");
        marcar("oid-luis", "TECNICO", orden, "EN_DESPLAZAMIENTO").andExpect(status().isOk());

        como("oid-sup", "SUPERVISOR", get("/api/workorders/" + orden))
                .andExpect(jsonPath("$.historial[3].estadoNuevo").value("POR_REASIGNAR"))
                .andExpect(jsonPath("$.historial[3].comentario").value("Liberada por Nombre de oid-ana: Pinchazo en la ruta, no llego"))
                .andExpect(jsonPath("$.historial[4].comentario").value("Asignada a Nombre de oid-luis"));
    }

    @Test
    void liberarExigeMotivoYQueLaOrdenSeaDelTecnico() throws Exception {
        long orden = nuevaOrden("oid-cli");
        asignar(orden, fichaDe("oid-ana")).andExpect(status().isOk());
        fichaDe("oid-otro");

        como("oid-ana", "TECNICO", put("/api/workorders/" + orden + "/liberacion").content("{\"motivo\":\"\"}"))
                .andExpect(status().isBadRequest());
        como("oid-otro", "TECNICO", put("/api/workorders/" + orden + "/liberacion")
                .content("{\"motivo\":\"No es mia pero igual\"}"))
                .andExpect(status().isForbidden());
        como("oid-cli", "CLIENTE", put("/api/workorders/" + orden + "/liberacion")
                .content("{\"motivo\":\"Quiero otro tecnico\"}"))
                .andExpect(status().isForbidden());
        // No se llega a POR_REASIGNAR con un cambio de estado suelto.
        marcar("oid-sup", "SUPERVISOR", orden, "POR_REASIGNAR").andExpect(status().isConflict());
    }

    @Test
    void unaOrdenSinTecnicoNoSeLibera() throws Exception {
        long orden = nuevaOrden("oid-cli");
        como("oid-sup", "SUPERVISOR", put("/api/workorders/" + orden + "/liberacion")
                .content("{\"motivo\":\"No hay tecnico disponible\"}"))
                .andExpect(status().isConflict());
    }

    @Test
    void elClienteCancelaSuOrdenAntesDeQueElTecnicoSalga() throws Exception {
        long orden = nuevaOrden("oid-cli");
        asignar(orden, fichaDe("oid-ana")).andExpect(status().isOk());

        como("oid-cli", "CLIENTE", put("/api/workorders/" + orden + "/status")
                .content("{\"status\":\"CANCELADA\",\"comentario\":\"Ya se soluciono solo\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("CANCELADA"));
        assertThat(ultimoEvento().tipoEvento()).isEqualTo("CANCELADA");
    }

    @Test
    void elClienteNoCancelaConElTecnicoEnCaminoNiOrdenesAjenas() throws Exception {
        long orden = nuevaOrden("oid-cli");
        asignar(orden, fichaDe("oid-ana")).andExpect(status().isOk());
        marcar("oid-ana", "TECNICO", orden, "EN_DESPLAZAMIENTO").andExpect(status().isOk());

        marcar("oid-cli", "CLIENTE", orden, "CANCELADA").andExpect(status().isConflict());
        marcar("oid-otro-cli", "CLIENTE", nuevaOrden("oid-cli"), "CANCELADA").andExpect(status().isForbidden());
        marcar("oid-cli", "CLIENTE", nuevaOrden("oid-cli"), "CERRADA").andExpect(status().isForbidden());
    }

    @Test
    void unCambioSobreUnaVersionViejaEs409() throws Exception {
        long orden = nuevaOrden("oid-cli");
        long ana = fichaDe("oid-ana");
        long luis = fichaDe("oid-luis");

        // Dos supervisores abren la misma orden y ven la misma version.
        long vista = cuerpo(como("oid-sup", "SUPERVISOR", get("/api/workorders/" + orden))).get("orden").get("version").asLong();

        como("oid-sup", "SUPERVISOR", put("/api/workorders/" + orden + "/asignacion")
                .content("{\"tecnicoId\":" + ana + ",\"version\":" + vista + "}"))
                .andExpect(status().isOk());
        // El segundo asigna con la version que tenia en pantalla: ya no vale.
        como("oid-sup2", "SUPERVISOR", put("/api/workorders/" + orden + "/asignacion")
                .content("{\"tecnicoId\":" + luis + ",\"version\":" + vista + "}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("CONFLICTO"));
    }

    @Test
    void noSeDesactivaUnTecnicoConOrdenesActivas() throws Exception {
        long orden = nuevaOrden("oid-cli");
        long ana = fichaDe("oid-ana");
        asignar(orden, ana).andExpect(status().isOk());

        como("oid-sup", "SUPERVISOR", delete("/api/workorders/tecnicos/" + ana))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.mensaje").value(org.hamcrest.Matchers.containsString("#" + orden)));

        // Con la orden cerrada ya se puede.
        marcar("oid-ana", "TECNICO", orden, "EN_DESPLAZAMIENTO").andExpect(status().isOk());
        marcar("oid-ana", "TECNICO", orden, "EN_EJECUCION").andExpect(status().isOk());
        marcar("oid-ana", "TECNICO", orden, "CERRADA").andExpect(status().isOk());
        como("oid-sup", "SUPERVISOR", delete("/api/workorders/tecnicos/" + ana)).andExpect(status().isOk());
    }
}
