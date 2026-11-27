package cl.duoc.digitalfix.workorders.service;

import cl.duoc.digitalfix.workorders.config.ContextoEmpresa;
import cl.duoc.digitalfix.workorders.config.Permisos;
import cl.duoc.digitalfix.workorders.domain.EstadoOrden;
import cl.duoc.digitalfix.workorders.domain.OrdenDeTrabajo;
import cl.duoc.digitalfix.workorders.domain.Tecnico;
import cl.duoc.digitalfix.workorders.error.AccesoDenegado;
import cl.duoc.digitalfix.workorders.error.Conflicto;
import cl.duoc.digitalfix.workorders.error.RecursoNoEncontrado;
import cl.duoc.digitalfix.workorders.error.SolicitudInvalida;
import cl.duoc.digitalfix.workorders.repository.OrdenDeTrabajoRepository;
import cl.duoc.digitalfix.workorders.repository.TecnicoRepository;
import cl.duoc.digitalfix.workorders.web.dto.TecnicoRespuestaDto;
import cl.duoc.digitalfix.workorders.web.dto.TecnicoSolicitudDto;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

/** Tecnicos de terreno de la empresa. Los gestiona el ADMIN o el SUPERVISOR. */
@Service
public class TecnicoService {

    private static final Logger log = LoggerFactory.getLogger(TecnicoService.class);

    private final TecnicoRepository repository;
    private final OrdenDeTrabajoRepository ordenes;

    public TecnicoService(TecnicoRepository repository, OrdenDeTrabajoRepository ordenes) {
        this.repository = repository;
        this.ordenes = ordenes;
    }

    @Transactional(readOnly = true)
    public List<TecnicoRespuestaDto> listar(boolean soloActivos, ContextoEmpresa contexto) {
        Permisos.exigirAlguno(contexto, Permisos.GESTION);
        List<Tecnico> tecnicos = soloActivos
                ? repository.findByEmpresaIdAndActivoTrueOrderByNombreAsc(contexto.companyId())
                : repository.findByEmpresaIdOrderByNombreAsc(contexto.companyId());
        return tecnicos.stream().map(TecnicoRespuestaDto::desde).toList();
    }

    @Transactional
    public TecnicoRespuestaDto crear(TecnicoSolicitudDto dto, ContextoEmpresa contexto) {
        Permisos.exigirAlguno(contexto, Permisos.GESTION);
        String email = normalizarEmail(dto.email());
        if (repository.existsByEmpresaIdAndEmailIgnoreCase(contexto.companyId(), email)) {
            throw new Conflicto("Ya existe un tecnico con el correo " + email + ".");
        }
        Tecnico tecnico = new Tecnico(contexto.companyId(), dto.nombre().trim(), email,
                limpiar(dto.telefono()), limpiar(dto.especialidad()));
        return TecnicoRespuestaDto.desde(repository.save(tecnico));
    }

    @Transactional
    public TecnicoRespuestaDto actualizar(Long id, TecnicoSolicitudDto dto, ContextoEmpresa contexto) {
        Permisos.exigirAlguno(contexto, Permisos.GESTION);
        Tecnico tecnico = buscarDeLaEmpresa(id, contexto);
        String email = normalizarEmail(dto.email());
        if (repository.existsByEmpresaIdAndEmailIgnoreCaseAndIdNot(contexto.companyId(), email, id)) {
            throw new Conflicto("Ya existe otro tecnico con el correo " + email + ".");
        }
        tecnico.actualizar(dto.nombre().trim(), email, limpiar(dto.telefono()), limpiar(dto.especialidad()));
        if (Boolean.TRUE.equals(dto.activo())) {
            tecnico.reactivar();
        } else if (Boolean.FALSE.equals(dto.activo()) && tecnico.isActivo()) {
            exigirSinOrdenesActivas(tecnico, contexto);
            tecnico.desactivar();
        }
        return TecnicoRespuestaDto.desde(repository.save(tecnico));
    }

    /** Baja logica: no se borra para no perder a quien atendio ordenes pasadas. */
    @Transactional
    public TecnicoRespuestaDto desactivar(Long id, ContextoEmpresa contexto) {
        Permisos.exigirAlguno(contexto, Permisos.GESTION);
        Tecnico tecnico = buscarDeLaEmpresa(id, contexto);
        exigirSinOrdenesActivas(tecnico, contexto);
        tecnico.desactivar();
        return TecnicoRespuestaDto.desde(repository.save(tecnico));
    }

    /**
     * Un tecnico con ordenes a cargo (asignadas, en camino o en ejecucion) no
     * se desactiva: esas ordenes quedarian con un tecnico que ya no puede
     * entrar. Primero hay que reasignarlas o liberarlas.
     */
    private void exigirSinOrdenesActivas(Tecnico tecnico, ContextoEmpresa contexto) {
        List<OrdenDeTrabajo> activas = ordenes.findByEmpresaIdAndTecnicoIdAndEstadoIn(contexto.companyId(),
                tecnico.getId(), EnumSet.of(EstadoOrden.ASIGNADA, EstadoOrden.EN_DESPLAZAMIENTO, EstadoOrden.EN_EJECUCION));
        if (!activas.isEmpty()) {
            String numeros = activas.stream().map(o -> "#" + o.getId()).collect(Collectors.joining(", "));
            throw new Conflicto(tecnico.getNombre() + " tiene " + activas.size()
                    + (activas.size() == 1 ? " orden activa (" : " ordenes activas (") + numeros
                    + "). Reasignalas antes de desactivarlo.");
        }
    }

    /** Tecnico de la empresa del contexto. Si es de otra empresa, responde como si no existiera. */
    @Transactional(readOnly = true)
    public Tecnico buscarDeLaEmpresa(Long id, ContextoEmpresa contexto) {
        if (id == null) {
            throw new SolicitudInvalida("Falta el id del tecnico.");
        }
        return repository.findByIdAndEmpresaId(id, contexto.companyId())
                .orElseThrow(() -> new RecursoNoEncontrado("Tecnico no encontrado"));
    }

    /**
     * La ficha del TECNICO que esta llamando. Se busca por su cuenta (oid); si
     * aun no esta vinculada, se busca por el correo con que inicio sesion y se
     * vincula. Si tampoco existe una ficha con ese correo, se crea con los
     * datos de su cuenta (nombre y correo): el rol ya viene asignado en el
     * tenant, asi que nadie tiene que volver a darlo de alta a mano.
     */
    @Transactional
    public Tecnico delUsuario(ContextoEmpresa contexto) {
        Permisos.exigirAlguno(contexto, Permisos.TECNICO);
        if (contexto.userOid() == null || contexto.userOid().isBlank()) {
            throw new AccesoDenegado("No se pudo identificar tu cuenta.");
        }

        Optional<Tecnico> vinculado = repository.findByEmpresaIdAndUsuarioOid(contexto.companyId(), contexto.userOid());
        Tecnico tecnico = vinculado.orElseGet(() -> vincularOCrear(contexto));

        if (!tecnico.isActivo()) {
            throw new AccesoDenegado("Tu ficha de tecnico esta desactivada. Habla con tu supervisor.");
        }
        return tecnico;
    }

    private Tecnico vincularOCrear(ContextoEmpresa contexto) {
        String email = normalizarEmail(contexto.email());
        if (email == null) {
            throw new RecursoNoEncontrado("Tu cuenta no trae correo, asi que no se puede crear tu ficha de tecnico. "
                    + "Pide al supervisor que te agregue.");
        }
        Optional<Tecnico> porCorreo = repository.findByEmpresaIdAndEmailIgnoreCase(contexto.companyId(), email);
        if (porCorreo.isPresent()) {
            Tecnico tecnico = porCorreo.get();
            if (tecnico.getUsuarioOid() != null) {
                throw new Conflicto("La ficha de " + tecnico.getNombre() + " ya esta vinculada a otra cuenta.");
            }
            tecnico.vincularCuenta(contexto.userOid());
            log.info("Ficha de tecnico {} vinculada a su cuenta por el correo {}.", tecnico.getId(), email);
            return repository.save(tecnico);
        }
        Tecnico nuevo = new Tecnico(contexto.companyId(), nombreDesde(contexto, email), email, null, null);
        nuevo.vincularCuenta(contexto.userOid());
        nuevo = repository.save(nuevo);
        log.info("Ficha de tecnico {} creada desde la cuenta {} ({}).", nuevo.getId(), contexto.userOid(), email);
        return nuevo;
    }

    /** El nombre de la cuenta; si no viene, la parte del correo antes de la arroba. */
    private static String nombreDesde(ContextoEmpresa contexto, String email) {
        String nombre = contexto.nombre();
        if (nombre == null || nombre.isBlank()) {
            nombre = email.substring(0, email.indexOf('@') > 0 ? email.indexOf('@') : email.length());
        }
        nombre = nombre.trim();
        return nombre.length() <= 120 ? nombre : nombre.substring(0, 120);
    }

    private static String normalizarEmail(String email) {
        return email == null ? null : email.trim().toLowerCase();
    }

    private static String limpiar(String texto) {
        return texto == null || texto.isBlank() ? null : texto.trim();
    }
}
