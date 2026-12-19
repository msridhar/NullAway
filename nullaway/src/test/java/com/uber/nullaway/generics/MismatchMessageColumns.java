package com.uber.nullaway.generics;

/** Maps a diagnostic caret column back to the wildcard in a printed type line. */
public final class MismatchMessageColumns {
  private MismatchMessageColumns() {}

  /** Returns whether the given display column contains a bare, uncaptured wildcard. */
  public static boolean marksBareWildcard(String line, int column) {
    int[] columns = NullabilityMismatchMessage.displayColumns(line);
    for (int i = line.indexOf('?'); i >= 0; i = line.indexOf('?', i + 1)) {
      if (columns[i] == column) {
        return !line.startsWith("? ", i) && !line.substring(0, i).endsWith("capture of ");
      }
    }
    return false;
  }
}
