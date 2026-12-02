package kr.ac.dankook.launch.common.error;

import org.springframework.dao.DataAccessException;

public final class Constraints {
  public static boolean violated(DataAccessException e, String constraintName) {
    Throwable t = e;
    while (t != null) {
      if (t instanceof org.postgresql.util.PSQLException p
          && p.getServerErrorMessage() != null
          && constraintName.equals(p.getServerErrorMessage().getConstraint())) return true;
      t = t.getCause();
    }
    return false;
  }
}
