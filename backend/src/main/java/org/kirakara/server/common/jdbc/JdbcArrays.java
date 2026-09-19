package org.kirakara.server.common.jdbc;

import java.lang.reflect.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

public final class JdbcArrays {

    private JdbcArrays() {
    }

    public static List<String> idStrings(ResultSet resultSet, String column) throws SQLException {
        java.sql.Array sqlArray = resultSet.getArray(column);
        if (sqlArray == null) {
            return List.of();
        }
        try {
            Object values = sqlArray.getArray();
            int length = Array.getLength(values);
            List<String> result = new ArrayList<>(length);
            for (int index = 0; index < length; index++) {
                result.add(String.valueOf(Array.get(values, index)));
            }
            return List.copyOf(result);
        } finally {
            sqlArray.free();
        }
    }
}
