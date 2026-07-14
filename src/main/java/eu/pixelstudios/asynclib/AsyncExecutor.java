package eu.pixelstudios.asynclib;

import java.sql.Connection;
import java.util.concurrent.*;
import java.util.function.BiConsumer;
import java.util.function.Function;

public final class AsyncExecutor {

    private static AsyncExecutor instance;

    private final Executor syncExecutor;
    private final ExecutorService asyncPool;
    private final ScheduledExecutorService scheduler;
    private final MySQLConnectionPool mysqlPool; // may be null if MySQL isn't needed

    private AsyncExecutor(Executor syncExecutor, ExecutorService asyncPool, MySQLConfig mysqlConfig) {
        this.syncExecutor = syncExecutor;
        this.asyncPool = asyncPool;
        this.scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "asynclib-scheduler");
            t.setDaemon(true);
            return t;
        });
        this.mysqlPool = mysqlConfig != null ? new MySQLConnectionPool(mysqlConfig) : null;
    }

    /**
     * Call once at application/plugin startup.
     *
     * @param syncExecutor decides how callbacks are run "synchronously"
     * @param mysqlConfig  MySQL credentials, or null if not needed
     */
    public static synchronized void init(Executor syncExecutor, MySQLConfig mysqlConfig) {
        init(syncExecutor, Executors.newCachedThreadPool(), mysqlConfig);
    }

    /**
     * Same as {@link #init(Executor, MySQLConfig)}, but with a custom
     * ExecutorService for the async work (e.g. to cap the thread count
     * instead of using an unbounded cached thread pool).
     */
    public static synchronized void init(Executor syncExecutor, ExecutorService asyncPool, MySQLConfig mysqlConfig) {
        if (instance != null) {
            throw new IllegalStateException("AsyncExecutor has already been initialized");
        }
        instance = new AsyncExecutor(syncExecutor, asyncPool, mysqlConfig);
    }

    public static AsyncExecutor getInstance() {
        if (instance == null) {
            throw new IllegalStateException("AsyncExecutor.init(...) must be called first");
        }
        return instance;
    }

    public static synchronized void shutdown() {
        if (instance == null) return;
        instance.asyncPool.shutdown();
        instance.scheduler.shutdown();
        if (instance.mysqlPool != null) instance.mysqlPool.shutdown();
        instance = null;
    }

    /**
     * Runs function(conn) on an async thread, using a pooled connection to
     * the given database. callback is then invoked via the syncExecutor
     * with the result (or error).
     */
    public <T> void submitMySQLAsyncTask(String database, Function<Connection, T> function,
                                          BiConsumer<T, Throwable> callback) {
        if (mysqlPool == null) {
            throw new IllegalStateException("AsyncExecutor was initialized without a MySQLConfig");
        }
        asyncPool.submit(() -> {
            T result = null;
            Throwable error = null;
            try (Connection conn = mysqlPool.getConnection(database)) {
                result = function.apply(conn);
            } catch (Exception e) {
                error = e;
            }
            T finalResult = result;
            Throwable finalError = error;
            syncExecutor.execute(() -> callback.accept(finalResult, finalError));
        });
    }

    /**
     * Runs task on an async thread; callback is then invoked via the
     * syncExecutor with the result (or error).
     */
    public <T> void submitAsyncTask(Callable<T> task, BiConsumer<T, Throwable> callback) {
        asyncPool.submit(() -> {
            T result = null;
            Throwable error = null;
            try {
                result = task.call();
            } catch (Exception e) {
                error = e;
            }
            T finalResult = result;
            Throwable finalError = error;
            syncExecutor.execute(() -> callback.accept(finalResult, finalError));
        });
    }

    /**
     * Runs task after delay/unit via the syncExecutor
     * (replacement for the old tick-based submitClosureTask).
     */
    public void submitDelayedTask(long delay, TimeUnit unit, Runnable task) {
        scheduler.schedule(() -> syncExecutor.execute(task), delay, unit);
    }
}
