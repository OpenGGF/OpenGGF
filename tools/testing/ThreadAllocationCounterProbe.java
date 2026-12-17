import com.sun.management.ThreadMXBean;
import java.lang.management.ManagementFactory;

/**
 * Detect bytes charged between consecutive thread allocation reads with no workload.
 * Run with a JDK alone, first with -Xbatch and then with -Xint. Use "id" or "current"
 * to select the counter. Origin: OpenAL cursor check, Integration smoke 50148047521.
 */
public final class ThreadAllocationCounterProbe {
    public static void main(String[] args) {
        if (args.length != 1 || !(args[0].equals("id") || args[0].equals("current"))) {
            throw new IllegalArgumentException("Expected id or current");
        }
        ThreadMXBean bean = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        if (!bean.isThreadAllocatedMemoryEnabled()) bean.setThreadAllocatedMemoryEnabled(true);
        long[] readings = new long[100_000];
        if (args[0].equals("id")) {
            long id = Thread.currentThread().threadId();
            for (int i = 0; i < readings.length; i++) readings[i] = bean.getThreadAllocatedBytes(id);
        } else {
            for (int i = 0; i < readings.length; i++) readings[i] = bean.getCurrentThreadAllocatedBytes();
        }

        // Even formatting one result during the loop would change the next reading.
        if (readings[0] < 0) throw new IllegalStateException("Thread allocation unavailable");
        int changes = 0;
        for (int i = 1; i < readings.length; i++) {
            long delta = readings[i] - readings[i - 1];
            if (delta == 0) continue;
            changes++;
            if (changes <= 10) {
                System.out.printf("Read %,d changed by %,d bytes%n", i + 1, delta);
            }
        }
        System.out.printf("%,d changes in %,d reads%n", changes, readings.length);
    }
}
