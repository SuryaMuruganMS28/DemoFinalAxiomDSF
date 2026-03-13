package com.mphasis.axiomdsf.cli;

/**
 * Displays a spinning timer animation on the console while an operation is in progress.
 * Runs on a daemon thread and updates in-place using carriage return.
 */
public class TimerDisplay {

    private static final String[] SPINNER = {"⠋", "⠙", "⠹", "⠸", "⠼", "⠴", "⠦", "⠧", "⠇", "⠏"};

    private volatile boolean running;
    private Thread timerThread;
    private long startTime;

    /**
     * Start the timer display with the given message.
     */
    public void start(String message) {
        running = true;
        startTime = System.currentTimeMillis();
        timerThread = new Thread(() -> {
            int i = 0;
            while (running) {
                long elapsed = (System.currentTimeMillis() - startTime) / 1000;
                String spinner = SPINNER[i % SPINNER.length];
                System.out.print("\r  " + spinner + " " + message + " [" + formatTime(elapsed) + "]  ");
                System.out.flush();
                i++;
                try {
                    Thread.sleep(100);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
        }, "timer-display");
        timerThread.setDaemon(true);
        timerThread.start();
    }

    /**
     * Stop the timer and return elapsed seconds.
     */
    public long stop() {
        running = false;
        long elapsed = (System.currentTimeMillis() - startTime) / 1000;
        if (timerThread != null) {
            try { timerThread.join(500); } catch (InterruptedException ignored) {}
        }
        System.out.print("\r" + " ".repeat(120) + "\r");
        System.out.flush();
        return elapsed;
    }

    private String formatTime(long seconds) {
        if (seconds < 60) return seconds + "s";
        return (seconds / 60) + "m " + (seconds % 60) + "s";
    }
}
