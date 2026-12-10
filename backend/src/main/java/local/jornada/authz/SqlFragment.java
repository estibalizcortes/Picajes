package local.jornada.authz;

import java.util.List;

/** Condicion SQL parametrizada: el texto lo construye el codigo, los valores se enlazan. */
public record SqlFragment(String sql, List<Object> params) {

    public static SqlFragment none() {
        return new SqlFragment("false", List.of());
    }

    public static SqlFragment all() {
        return new SqlFragment("true", List.of());
    }
}
