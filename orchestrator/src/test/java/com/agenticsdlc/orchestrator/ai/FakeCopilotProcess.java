package com.agenticsdlc.orchestrator.ai;

/** Local subprocess fixture; no external service or authentication required. */
public final class FakeCopilotProcess {
    public static void main(String[] args) throws Exception {
        switch (args[0]) {
            case "success" -> System.out.println("AGENT_READY");
            case "empty" -> System.out.println(" ");
            case "auth" -> { System.err.println("Not logged in"); System.exit(1); }
            case "quota" -> { System.err.println("Quota exceeded"); System.exit(2); }
            case "unknown" -> { System.err.println("Unexpected error"); System.exit(3); }
            case "overflow" -> { System.out.print("x".repeat(16384)); System.out.flush(); }
            case "both" -> {
                for (int i = 0; i < 128; i++) {
                    System.out.print("o".repeat(1024));
                    System.err.print("e".repeat(1024));
                }
            }
            case "hang" -> Thread.sleep(30000);
            default -> throw new IllegalArgumentException("Unknown fixture mode");
        }
    }
}
