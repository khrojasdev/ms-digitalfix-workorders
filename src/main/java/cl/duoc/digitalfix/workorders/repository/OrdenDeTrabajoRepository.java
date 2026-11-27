package cl.duoc.digitalfix.workorders.repository;

import cl.duoc.digitalfix.workorders.domain.OrdenDeTrabajo;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface OrdenDeTrabajoRepository extends JpaRepository<OrdenDeTrabajo, Long> {
    // Buscar todas las órdenes de una empresa (para mantener el aislamiento de datos)
    List<OrdenDeTrabajo> findByEmpresaId(Long empresaId);

    // Las que creo un cliente: el CLIENTE solo sigue sus propias ordenes
    List<OrdenDeTrabajo> findByEmpresaIdAndCreadorId(Long empresaId, String creadorId);

    // Las ordenes asignadas a un tecnico, para su vista "Mis ordenes"
    List<OrdenDeTrabajo> findByEmpresaIdAndTecnicoIdOrderByFechaCreacionDesc(Long empresaId, Long tecnicoId);
    // Las que un tecnico tiene a cargo en ciertos estados (para no desactivarlo con trabajo pendiente)
    List<OrdenDeTrabajo> findByEmpresaIdAndTecnicoIdAndEstadoIn(Long empresaId, Long tecnicoId,
                                                                java.util.Collection<cl.duoc.digitalfix.workorders.domain.EstadoOrden> estados);
}