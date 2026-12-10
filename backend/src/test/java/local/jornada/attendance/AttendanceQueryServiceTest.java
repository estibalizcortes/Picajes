package local.jornada.attendance;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import local.jornada.attendance.AttendanceViews.*;
import local.jornada.authz.AuthContext;
import local.jornada.common.ApiException;
import local.jornada.common.Page;
import local.jornada.tenancy.LocalDatabase;
import local.jornada.tenancy.LocalDbTestProfile;
import local.jornada.testsupport.TestAuth;
import local.jornada.testsupport.TestData;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Lecturas del registro horario con ambito historico. El reloj de pruebas es 2026-06-15T08:00Z. */
@QuarkusTest
@TestProfile(LocalDbTestProfile.class)
@EnabledIf("local.jornada.attendance.AttendanceQueryServiceTest#databaseAvailable")
class AttendanceQueryServiceTest {

    static boolean databaseAvailable() {
        return LocalDatabase.available();
    }

    private static final ZoneId MADRID = ZoneId.of("Europe/Madrid");

    @Inject
    AttendanceQueryService query;

    @Inject
    AttendanceService attendance;

    private static Instant at(String local) {
        return LocalDateTime.parse(local).atZone(MADRID).toInstant();
    }

    private record Env(UUID tenant, UUID c1, UUID c2, UUID employee, AuthContext admin) {
    }

    private Env env() {
        UUID tenant = TestData.tenant("Query " + UUID.randomUUID().toString().substring(0, 6));
        TestData.activeSubscription(tenant, TestData.PLAN_PROFESIONAL);
        UUID c1 = TestData.center(tenant, "C1");
        UUID c2 = TestData.center(tenant, "C2");
        UUID emp = TestData.employee(tenant, c1, "E1");
        return new Env(tenant, c1, c2, emp, TestAuth.admin(tenant));
    }

    private void ev(Env e, UUID center, String action, String local) {
        TestData.punchEvent(e.tenant(), e.employee(), center, action, at(local), "Europe/Madrid");
    }

    @Test
    @DisplayName("ATT-10 · un turno nocturno se agrupa en el dia de inicio y reparte 2 h + 6 h por dia local")
    void turnoNocturno() {
        Env e = env();
        ev(e, e.c1(), "ENTRADA", "2026-06-10T22:00:00");
        ev(e, e.c1(), "SALIDA", "2026-06-11T06:00:00");

        HistoryView h = query.history(e.admin(), e.employee(), LocalDate.of(2026, 6, 10), LocalDate.of(2026, 6, 11));
        assertThat(h.totalSeconds()).isEqualTo(8 * 3600);
        assertThat(h.provisional()).isFalse();
        DayView d10 = h.days().stream().filter(d -> d.date().equals(LocalDate.of(2026, 6, 10))).findFirst().orElseThrow();
        DayView d11 = h.days().stream().filter(d -> d.date().equals(LocalDate.of(2026, 6, 11))).findFirst().orElseThrow();
        assertThat(d10.workedSeconds()).isEqualTo(2 * 3600);
        assertThat(d11.workedSeconds()).isEqualTo(6 * 3600);
        assertThat(d10.sessions()).hasSize(1);               // la sesion cuelga del dia en que empezo
        assertThat(d11.sessions()).isEmpty();
        assertThat(d10.sessions().get(0).workedSeconds()).isEqualTo(8 * 3600);
    }

    @Test
    @DisplayName("una jornada abierta es PROVISIONAL y no se cierra sola")
    void jornadaAbierta() {
        Env e = env();
        // El reloj de pruebas marca las 10:00 hora de Madrid (08:00Z); se entro a las 08:00 locales.
        ev(e, e.c1(), "ENTRADA", "2026-06-15T08:00:00");
        HistoryView h = query.history(e.admin(), e.employee(), LocalDate.of(2026, 6, 15), LocalDate.of(2026, 6, 15));
        assertThat(h.provisional()).isTrue();
        assertThat(h.days().get(0).sessions().get(0).open()).isTrue();
        assertThat(h.days().get(0).sessions().get(0).end()).isNull();
    }

    @Test
    @DisplayName("el rango de consulta esta acotado (93 dias) y debe ser coherente")
    void rangos() {
        Env e = env();
        assertThatThrownBy(() -> query.history(e.admin(), e.employee(), LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 1)))
                .isInstanceOfSatisfying(ApiException.class, x -> assertThat(x.code()).isEqualTo("RANGO_INVALIDO"));
        assertThatThrownBy(() -> query.history(e.admin(), e.employee(), LocalDate.of(2026, 6, 5), LocalDate.of(2026, 6, 1)))
                .isInstanceOf(ApiException.class);
    }

    @Test
    @DisplayName("§5 · un traslado NO concede acceso retroactivo: cada centro ve solo lo de su periodo")
    void pertenenciaHistorica() {
        Env e = env();
        ev(e, e.c1(), "ENTRADA", "2026-06-05T08:00:00");
        ev(e, e.c1(), "SALIDA", "2026-06-05T16:00:00");
        TestData.transfer(e.tenant(), e.employee(), e.c2(), LocalDate.of(2026, 6, 10));
        ev(e, e.c2(), "ENTRADA", "2026-06-12T08:00:00");
        ev(e, e.c2(), "SALIDA", "2026-06-12T16:00:00");

        AuthContext hr1 = TestAuth.hrOfCenter(e.tenant(), e.c1());
        AuthContext hr2 = TestAuth.hrOfCenter(e.tenant(), e.c2());
        LocalDate from = LocalDate.of(2026, 6, 1);
        LocalDate to = LocalDate.of(2026, 6, 15);

        Page<EventView> admin = query.events(e.admin(), from, to, null, null, 0, 50);
        Page<EventView> seen1 = query.events(hr1, from, to, null, null, 0, 50);
        Page<EventView> seen2 = query.events(hr2, from, to, null, null, 0, 50);
        assertThat(admin.total()).isEqualTo(4);
        assertThat(seen1.items()).extracting(EventView::at)
                .containsExactlyInAnyOrder(at("2026-06-05T08:00:00"), at("2026-06-05T16:00:00"));
        assertThat(seen2.items()).extracting(EventView::at)
                .containsExactlyInAnyOrder(at("2026-06-12T08:00:00"), at("2026-06-12T16:00:00"));
        // El TOTAL tambien se calcula dentro del ambito: no filtra "despues de paginar".
        assertThat(seen1.total()).isEqualTo(2);
        assertThat(seen2.total()).isEqualTo(2);
        // El historial de la persona respeta el mismo ambito.
        assertThat(query.history(hr1, e.employee(), from, to).days()).hasSize(1);
        assertThat(query.history(hr2, e.employee(), from, to).days()).hasSize(1);
        assertThat(query.history(e.admin(), e.employee(), from, to).days()).hasSize(2);
    }

    @Test
    @DisplayName("un trabajador solo lee SU registro; el de un companero queda vacio")
    void trabajadorSoloSuRegistro() {
        Env e = env();
        UUID other = TestData.employee(e.tenant(), e.c1(), "E2");
        TestData.punchEvent(e.tenant(), other, e.c1(), "ENTRADA", at("2026-06-14T08:00:00"), "Europe/Madrid");
        TestData.punchEvent(e.tenant(), other, e.c1(), "SALIDA", at("2026-06-14T16:00:00"), "Europe/Madrid");
        ev(e, e.c1(), "ENTRADA", "2026-06-14T09:00:00");
        ev(e, e.c1(), "SALIDA", "2026-06-14T17:00:00");

        AuthContext me = TestAuth.worker(e.tenant(), e.employee());
        LocalDate d = LocalDate.of(2026, 6, 14);
        assertThat(query.history(me, null, d, d).totalSeconds()).isEqualTo(8 * 3600);
        assertThat(query.history(me, other, d, d).days()).isEmpty();           // no ve al companero
        assertThat(query.events(me, d, d, null, null, 0, 50).total()).isEqualTo(2);   // solo los suyos
    }

    @Test
    @DisplayName("«Mi jornada»: estado, siguiente accion valida y centros permitidos")
    void miJornada() {
        Env e = env();
        AuthContext me = TestAuth.worker(e.tenant(), e.employee());
        MeView before = query.me(me);
        assertThat(before.state()).isEqualTo("FUERA");
        assertThat(before.nextActions()).containsExactly("ENTRADA");
        assertThat(before.centers()).extracting(CenterRef::id).containsExactly(e.c1());
        assertThat(before.lastEvent()).isNull();

        UUID actor = TestData.identity("actor");
        attendance.punch(e.tenant(), actor, null, new PunchRequest(e.employee(), e.c1(), PunchAction.ENTRADA,
                UUID.randomUUID(), PunchRequest.PunchSource.WEB));
        MeView after = query.me(me);
        assertThat(after.state()).isEqualTo("TRABAJANDO");
        assertThat(after.nextActions()).containsExactlyInAnyOrder("INICIO_PAUSA", "SALIDA");
        assertThat(after.lastEvent().action()).isEqualTo("ENTRADA");
        assertThat(after.openCenterId()).isEqualTo(e.c1());

        assertThatThrownBy(() -> query.me(e.admin()))   // administrador sin empleado vinculado
                .isInstanceOfSatisfying(ApiException.class, x -> assertThat(x.code()).isEqualTo("SIN_EMPLEADO_ACTIVO"));
    }

    @Test
    @DisplayName("la paginacion de fichajes esta acotada y filtra por centro")
    void paginacion() {
        Env e = env();
        for (int i = 1; i <= 6; i++) {
            ev(e, e.c1(), i % 2 == 1 ? "ENTRADA" : "SALIDA", "2026-06-" + String.format("%02d", i) + "T08:00:00");
        }
        assertThat(query.events(e.admin(), LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 15), null, null, 0, 5000).size())
                .isEqualTo(100);
        assertThat(query.events(e.admin(), LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 15), null, e.c1(), 0, 2).items())
                .hasSize(2);
        assertThat(query.events(e.admin(), LocalDate.of(2026, 6, 1), LocalDate.of(2026, 6, 15), null, e.c2(), 0, 10).total())
                .isZero();
    }
}
