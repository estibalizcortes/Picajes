package local.jornada.licensing;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.LocalDate;

import static local.jornada.licensing.SubscriptionStatus.*;
import static org.assertj.core.api.Assertions.assertThat;

/** Transiciones temporales de la tabla de estados (spec §7). LIC-04, LIC-05, LIC-06. */
class LicenseStatusTest {

    private static final LocalDate END = LocalDate.of(2026, 6, 30);

    private static SubscriptionStatus eff(SubscriptionStatus stored, LocalDate today) {
        return LicenseService.effectiveStatus(stored, END, END, null, null, false, today);
    }

    @ParameterizedTest(name = "TRIAL con fin 30/06: el {0} es {1}")
    @CsvSource({
            "2026-06-01,TRIAL", "2026-06-30,TRIAL",       // el propio dia de vencimiento aun es TRIAL
            "2026-07-01,GRACE", "2026-07-15,GRACE",       // 15 dias naturales de gracia
            "2026-07-16,RESTRICTED", "2026-12-01,RESTRICTED"
    })
    @DisplayName("LIC-04 · un trial vence a GRACE y luego a RESTRICTED")
    void trial(LocalDate today, SubscriptionStatus expected) {
        assertThat(eff(TRIAL, today)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "ACTIVE con fin 30/06: el {0} es {1}")
    @CsvSource({
            "2026-06-30,ACTIVE", "2026-07-01,GRACE", "2026-07-15,GRACE", "2026-07-16,RESTRICTED"
    })
    @DisplayName("LIC-04 · una suscripcion activa sin renovar pasa a GRACE y luego a RESTRICTED")
    void active(LocalDate today, SubscriptionStatus expected) {
        assertThat(eff(ACTIVE, today)).isEqualTo(expected);
    }

    @Test
    @DisplayName("el fin de la gracia almacenado manda sobre el calculado")
    void graceExplicita() {
        LocalDate graceEnd = LocalDate.of(2026, 8, 31);
        assertThat(LicenseService.effectiveStatus(ACTIVE, null, END, graceEnd, null, false,
                LocalDate.of(2026, 8, 31))).isEqualTo(GRACE);
        assertThat(LicenseService.effectiveStatus(ACTIVE, null, END, graceEnd, null, false,
                LocalDate.of(2026, 9, 1))).isEqualTo(RESTRICTED);
        assertThat(LicenseService.effectiveStatus(GRACE, null, END, graceEnd, null, false,
                LocalDate.of(2026, 8, 31))).isEqualTo(GRACE);
        assertThat(LicenseService.effectiveStatus(GRACE, null, END, graceEnd, null, false,
                LocalDate.of(2026, 9, 1))).isEqualTo(RESTRICTED);
    }

    @Test
    @DisplayName("RESTRICTED solo sale por regularizacion manual, nunca por el paso del tiempo")
    void restrictedEsPegajoso() {
        assertThat(eff(RESTRICTED, LocalDate.of(2030, 1, 1))).isEqualTo(RESTRICTED);
    }

    @Test
    @DisplayName("LIC-06 · cancelar SIN entrega confirmada no cierra el servicio: queda RESTRICTED")
    void cancelarSinEntrega() {
        LocalDate closing = LocalDate.of(2026, 9, 30);
        assertThat(LicenseService.effectiveStatus(CANCELLED, null, END, null, closing, false,
                LocalDate.of(2026, 10, 15))).isEqualTo(RESTRICTED);
    }

    @Test
    @DisplayName("LIC-06 · con entrega confirmada y fecha cumplida, CANCELLED; antes de la fecha sigue operativa")
    void cancelarConEntrega() {
        LocalDate closing = LocalDate.of(2026, 9, 30);
        assertThat(LicenseService.effectiveStatus(CANCELLED, null, END, null, closing, true,
                LocalDate.of(2026, 9, 29))).isEqualTo(ACTIVE);
        assertThat(LicenseService.effectiveStatus(CANCELLED, null, END, null, closing, true,
                LocalDate.of(2026, 9, 30))).isEqualTo(CANCELLED);
    }

    @Test
    @DisplayName("CANCELLED sin fecha acordada nunca cierra por si solo")
    void cancelarSinFecha() {
        assertThat(LicenseService.effectiveStatus(CANCELLED, null, END, null, null, true,
                LocalDate.of(2040, 1, 1))).isEqualTo(ACTIVE);
    }

    @Test
    @DisplayName("la nube de derechos: solo CANCELLED impide fichar; RESTRICTED y GRACE no")
    void derechos() {
        for (SubscriptionStatus s : SubscriptionStatus.values()) {
            Entitlements e = new Entitlements(s, s, "X", 1, 1, 1, java.util.Set.of(), null, null);
            assertThat(e.canPunch()).as("canPunch en %s", s).isEqualTo(s != CANCELLED);
            assertThat(e.canGrow()).as("canGrow en %s", s)
                    .isEqualTo(s == TRIAL || s == ACTIVE || s == GRACE);
        }
    }

    @Test
    @DisplayName("las funciones esenciales estan marcadas y son las cinco de la especificacion")
    void esenciales() {
        assertThat(Feature.ESSENTIAL).containsExactlyInAnyOrder(Feature.FICHAJE, Feature.HISTORIAL,
                Feature.CORRECCIONES, Feature.EXPORT_LEGAL, Feature.QUIOSCO);
        for (Feature f : Feature.values()) {
            assertThat(f.essential()).isEqualTo(Feature.ESSENTIAL.contains(f));
        }
    }
}
