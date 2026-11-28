package local.jornada.attendance;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Cobertura exhaustiva de la maquina de estados: 3 estados x 4 acciones. */
class AttendanceStateMachineTest {

    @ParameterizedTest(name = "{0} + {1} -> {2}")
    @CsvSource({
            "FUERA,ENTRADA,TRABAJANDO",
            "TRABAJANDO,INICIO_PAUSA,PAUSA",
            "PAUSA,FIN_PAUSA,TRABAJANDO",
            "TRABAJANDO,SALIDA,FUERA",
            "PAUSA,SALIDA,FUERA"
    })
    @DisplayName("transiciones validas de la especificacion §8")
    void transicionesValidas(AttendanceState from, PunchAction action, AttendanceState expected) {
        assertThat(AttendanceStateMachine.apply(from, action).newState()).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} + {1} rechazado")
    @CsvSource({
            "FUERA,INICIO_PAUSA", "FUERA,FIN_PAUSA", "FUERA,SALIDA",
            "TRABAJANDO,ENTRADA", "TRABAJANDO,FIN_PAUSA",
            "PAUSA,ENTRADA", "PAUSA,INICIO_PAUSA"
    })
    @DisplayName("el resto de las 12 combinaciones se rechaza (ATT-04, ATT-08)")
    void transicionesRechazadas(AttendanceState from, PunchAction action) {
        assertThatThrownBy(() -> AttendanceStateMachine.apply(from, action))
                .isInstanceOf(InvalidTransitionException.class)
                .extracting(e -> ((InvalidTransitionException) e).currentState())
                .isEqualTo(from);
        assertThat(AttendanceStateMachine.isValid(from, action)).isFalse();
    }

    @Test
    @DisplayName("ATT-03 · salida desde pausa cierra la pausa sin inventar FIN_PAUSA")
    void salidaDesdePausaCierraLaPausa() {
        AttendanceStateMachine.Transition t =
                AttendanceStateMachine.apply(AttendanceState.PAUSA, PunchAction.SALIDA);
        assertThat(t.newState()).isEqualTo(AttendanceState.FUERA);
        assertThat(t.closesBreakAtExit()).isTrue();
    }

    @Test
    @DisplayName("la salida ordinaria no marca cierre de pausa")
    void salidaOrdinariaNoCierraPausa() {
        assertThat(AttendanceStateMachine.apply(AttendanceState.TRABAJANDO, PunchAction.SALIDA)
                .closesBreakAtExit()).isFalse();
    }

    @Test
    @DisplayName("se cubren las 12 combinaciones posibles")
    void coberturaCompleta() {
        int validas = 0;
        for (AttendanceState s : AttendanceState.values()) {
            for (PunchAction a : PunchAction.values()) {
                if (AttendanceStateMachine.isValid(s, a)) {
                    validas++;
                }
            }
        }
        assertThat(validas).isEqualTo(5);
    }
}
