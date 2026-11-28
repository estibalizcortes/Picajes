package local.jornada.attendance;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Casos de calculo de la especificacion §9.4. Son los ejemplos numericos
 * exactos del documento, no invenciones: turno nocturno, DST de adelanto y
 * retraso, pausa no remunerada y jornada partida.
 */
class WorkTimeCalculatorTest {

    private static final ZoneId MADRID = ZoneId.of("Europe/Madrid");
    private static final String CENTRO = "centro-1";

    private static Instant madrid(String isoLocal) {
        return LocalDateTime.parse(isoLocal).atZone(MADRID).toInstant();
    }

    private static WorkTimeCalculator.EffectiveEvent event(String isoLocal, PunchAction action,
                                                           boolean breakPaid) {
        return new WorkTimeCalculator.EffectiveEvent(madrid(isoLocal), action, CENTRO, MADRID, breakPaid);
    }

    @Test
    @DisplayName("ATT-10 · 22:00 del dia 10 a 06:00 del dia 11 = 8 h, repartidas 2 h + 6 h")
    void turnoNocturnoSinPausa() {
        List<WorkSession> sessions = WorkTimeCalculator.buildSessions(List.of(
                event("2026-02-10T22:00:00", PunchAction.ENTRADA, false),
                event("2026-02-11T06:00:00", PunchAction.SALIDA, false)));

        assertThat(sessions).hasSize(1);
        WorkSession s = sessions.get(0);
        assertThat(s.workedSeconds(Instant.now())).isEqualTo(8 * 3600);
        assertThat(s.localStartDate()).isEqualTo(LocalDate.parse("2026-02-10"));

        Map<LocalDate, Long> byDay = WorkTimeCalculator.secondsByLocalDay(sessions, Instant.now());
        assertThat(byDay).containsExactly(
                Map.entry(LocalDate.parse("2026-02-10"), 2L * 3600),
                Map.entry(LocalDate.parse("2026-02-11"), 6L * 3600));
    }

    @Test
    @DisplayName("§9.4 · con pausa no remunerada 01:00-01:30 el total es 7 h 30")
    void pausaNoRemuneradaSeExcluye() {
        List<WorkSession> sessions = WorkTimeCalculator.buildSessions(List.of(
                event("2026-02-10T22:00:00", PunchAction.ENTRADA, false),
                event("2026-02-11T01:00:00", PunchAction.INICIO_PAUSA, false),
                event("2026-02-11T01:30:00", PunchAction.FIN_PAUSA, false),
                event("2026-02-11T06:00:00", PunchAction.SALIDA, false)));

        WorkSession s = sessions.get(0);
        assertThat(s.workedSeconds(Instant.now())).isEqualTo(7 * 3600 + 30 * 60);
        assertThat(s.unpaidBreakSeconds()).isEqualTo(30 * 60);
        assertThat(s.paidBreakSeconds()).isZero();

        // El reparto por dia local descuenta la pausa en el dia en que ocurre.
        Map<LocalDate, Long> byDay = WorkTimeCalculator.secondsByLocalDay(sessions, Instant.now());
        assertThat(byDay.get(LocalDate.parse("2026-02-10"))).isEqualTo(2L * 3600);
        assertThat(byDay.get(LocalDate.parse("2026-02-11"))).isEqualTo(5L * 3600 + 30 * 60);
    }

    @Test
    @DisplayName("§9.4 · la pausa remunerada SI cuenta como tiempo efectivo")
    void pausaRemuneradaSeIncluye() {
        List<WorkSession> sessions = WorkTimeCalculator.buildSessions(List.of(
                event("2026-02-10T08:00:00", PunchAction.ENTRADA, false),
                event("2026-02-10T10:00:00", PunchAction.INICIO_PAUSA, true),
                event("2026-02-10T10:20:00", PunchAction.FIN_PAUSA, true),
                event("2026-02-10T16:00:00", PunchAction.SALIDA, false)));

        WorkSession s = sessions.get(0);
        assertThat(s.workedSeconds(Instant.now())).isEqualTo(8 * 3600);
        assertThat(s.paidBreakSeconds()).isEqualTo(20 * 60);
    }

    @Test
    @DisplayName("ATT-11 · noche de adelanto en Europe/Madrid: 22:00-06:00 = 7 h")
    void dstAdelanto() {
        // 2026-03-29: 02:00 CET -> 03:00 CEST. Se pierde una hora real.
        List<WorkSession> sessions = WorkTimeCalculator.buildSessions(List.of(
                event("2026-03-28T22:00:00", PunchAction.ENTRADA, false),
                event("2026-03-29T06:00:00", PunchAction.SALIDA, false)));

        assertThat(sessions.get(0).workedSeconds(Instant.now())).isEqualTo(7 * 3600);
    }

    @Test
    @DisplayName("ATT-11 · noche de retraso en Europe/Madrid: 22:00-06:00 = 9 h")
    void dstRetraso() {
        // 2026-10-25: 03:00 CEST -> 02:00 CET. Se gana una hora real.
        List<WorkSession> sessions = WorkTimeCalculator.buildSessions(List.of(
                event("2026-10-24T22:00:00", PunchAction.ENTRADA, false),
                event("2026-10-25T06:00:00", PunchAction.SALIDA, false)));

        assertThat(sessions.get(0).workedSeconds(Instant.now())).isEqualTo(9 * 3600);
    }

    @Test
    @DisplayName("ATT-12 · jornada partida: dos sesiones, total sin duplicar")
    void jornadaPartida() {
        List<WorkSession> sessions = WorkTimeCalculator.buildSessions(List.of(
                event("2026-05-04T09:00:00", PunchAction.ENTRADA, false),
                event("2026-05-04T13:00:00", PunchAction.SALIDA, false),
                event("2026-05-04T16:00:00", PunchAction.ENTRADA, false),
                event("2026-05-04T20:00:00", PunchAction.SALIDA, false)));

        assertThat(sessions).hasSize(2);
        long total = sessions.stream().mapToLong(s -> s.workedSeconds(Instant.now())).sum();
        assertThat(total).isEqualTo(8 * 3600);

        Map<LocalDate, Long> byDay = WorkTimeCalculator.secondsByLocalDay(sessions, Instant.now());
        assertThat(byDay).containsExactly(Map.entry(LocalDate.parse("2026-05-04"), 8L * 3600));
    }

    @Test
    @DisplayName("ATT-03 · PAUSA + SALIDA cierra la pausa en la hora real de salida")
    void salidaDesdePausa() {
        List<WorkSession> sessions = WorkTimeCalculator.buildSessions(List.of(
                event("2026-05-04T09:00:00", PunchAction.ENTRADA, false),
                event("2026-05-04T13:00:00", PunchAction.INICIO_PAUSA, false),
                event("2026-05-04T13:30:00", PunchAction.SALIDA, false)));

        WorkSession s = sessions.get(0);
        assertThat(s.unpaidBreaks()).hasSize(1);
        assertThat(s.unpaidBreakSeconds()).isEqualTo(30 * 60);
        assertThat(s.workedSeconds(Instant.now())).isEqualTo(4 * 3600);
        assertThat(s.open()).isFalse();
    }

    @Test
    @DisplayName("§6.1 · jornada abierta: total provisional, nunca salida inventada")
    void jornadaAbiertaEsProvisional() {
        List<WorkSession> sessions = WorkTimeCalculator.buildSessions(List.of(
                event("2026-05-04T09:00:00", PunchAction.ENTRADA, false)));

        WorkSession s = sessions.get(0);
        assertThat(s.open()).isTrue();
        assertThat(s.endedAt()).isEmpty();
        assertThat(s.workedSeconds(madrid("2026-05-04T11:30:00"))).isEqualTo(2 * 3600 + 30 * 60);
    }

    @Test
    @DisplayName("§9.4 · nocturnidad: minutos en franja 22:00-06:00, sin plus salarial")
    void nocturnidad() {
        List<WorkSession> sessions = WorkTimeCalculator.buildSessions(List.of(
                event("2026-02-10T20:00:00", PunchAction.ENTRADA, false),
                event("2026-02-11T02:00:00", PunchAction.SALIDA, false)));

        long night = WorkTimeCalculator.nightSeconds(sessions, Instant.now(),
                LocalTime.of(22, 0), LocalTime.of(6, 0));
        assertThat(night).isEqualTo(4 * 3600);   // 22:00 -> 02:00
    }

    @Test
    @DisplayName("cambio de mes: la sesion aporta a dos meses distintos")
    void cambioDeMes() {
        List<WorkSession> sessions = WorkTimeCalculator.buildSessions(List.of(
                event("2026-01-31T22:00:00", PunchAction.ENTRADA, false),
                event("2026-02-01T06:00:00", PunchAction.SALIDA, false)));

        Map<LocalDate, Long> byDay = WorkTimeCalculator.secondsByLocalDay(sessions, Instant.now());
        assertThat(byDay.get(LocalDate.parse("2026-01-31"))).isEqualTo(2L * 3600);
        assertThat(byDay.get(LocalDate.parse("2026-02-01"))).isEqualTo(6L * 3600);
    }

    @Test
    @DisplayName("año bisiesto: 28-feb a 29-feb de 2028 se reparte correctamente")
    void bisiesto() {
        List<WorkSession> sessions = WorkTimeCalculator.buildSessions(List.of(
                event("2028-02-28T23:00:00", PunchAction.ENTRADA, false),
                event("2028-02-29T07:00:00", PunchAction.SALIDA, false)));

        Map<LocalDate, Long> byDay = WorkTimeCalculator.secondsByLocalDay(sessions, Instant.now());
        assertThat(byDay.get(LocalDate.parse("2028-02-28"))).isEqualTo(3600L);
        assertThat(byDay.get(LocalDate.parse("2028-02-29"))).isEqualTo(7L * 3600);
    }
}
