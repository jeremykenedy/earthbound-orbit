package com.jeremykenedy.earthboundorbit;

public final class SettingsValues {
  public static final String[][] APPEARANCE = {
    {"clouds", "Moving clouds", "balanced", "off", "wisps", "balanced", "storm"},
    {"cloud_motion", "Cloud movement", "natural", "slow", "natural", "brisk"},
    {"sunlight", "Sunlight", "daylight", "daylight", "sunrise", "crescent"},
    {"distance", "Framing", "full", "wide", "full", "close"},
    {"exposure", "Exposure", "balanced", "cinema", "balanced", "bright"},
    {"frame_rate", "Frame rate", "balanced", "battery", "balanced", "smooth"}
  };

  private SettingsValues() {}

  public static int appearance(
      String key, String value, boolean randomize, java.util.Random random) {
    for (String[] row : APPEARANCE) {
      if (!row[0].equals(key)) continue;
      if (randomize || "random".equals(value)) return random.nextInt(row.length - 3);
      for (int i = 3; i < row.length; i++) if (row[i].equals(value)) return i - 3;
      return java.util.Arrays.asList(row).subList(3, row.length).indexOf(row[2]);
    }
    throw new IllegalArgumentException("Unknown appearance setting");
  }

  public static boolean isSupported(String key, String value) {
    if (key == null || value == null) return false;
    if ("stars".equals(key)) return oneOf(value, "sparse", "balanced", "dense", "packed", "random");
    if ("spin".equals(key)) return oneOf(value, "slow", "natural", "fast", "random");
    if ("atmosphere".equals(key)) return oneOf(value, "off", "subtle", "bright", "random");
    if ("camera".equals(key)) return oneOf(value, "steady", "drift", "orbit", "random");
    if ("randomize_all".equals(key)) return oneOf(value, "true", "false");
    for (String[] row : APPEARANCE) {
      if (row[0].equals(key)) {
        if ("random".equals(value)) return true;
        for (int i = 3; i < row.length; i++) if (row[i].equals(value)) return true;
      }
    }
    return false;
  }

  private static boolean oneOf(String value, String... allowed) {
    for (String option : allowed) if (option.equals(value)) return true;
    return false;
  }
}
