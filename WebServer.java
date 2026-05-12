import java.io.*;
import java.net.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.*;
import java.util.logging.*;
import java.util.concurrent.atomic.AtomicLong;

public class WebServer {
    private static final int PORT = 8080;
    private static final int THREAD_POOL_SIZE = 20;
    private static final Logger logger = Logger.getLogger(WebServer.class.getName());
    
    private ExecutorService threadPool;
    private ServerSocket serverSocket;
    private volatile boolean running = true;
    private AtomicLong requestCount = new AtomicLong(0);
    private AtomicLong totalResponseTime = new AtomicLong(0);

    public WebServer() {
        setupLogger();
        threadPool = Executors.newFixedThreadPool(THREAD_POOL_SIZE);
    }

    private void setupLogger() {
        try {
            FileHandler fh = new FileHandler("server.log", true);
            SimpleFormatter formatter = new SimpleFormatter() {
                @Override
                public synchronized String format(LogRecord record) {
                    return String.format("[%s] %s - %s%n",
                        LocalDateTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss")),
                        record.getLevel(),
                        record.getMessage());
                }
            };
            fh.setFormatter(formatter);
            logger.addHandler(fh);
            logger.setLevel(Level.ALL);
        } catch (IOException e) {
            System.out.println("Logger setup: " + e.getMessage());
        }
    }

    public void start() {
        try {
            serverSocket = new ServerSocket(PORT);
            logger.info("=== SERVER STARTED ===");
            logger.info("Running on http://localhost:" + PORT);
            logger.info("Thread Pool Size: " + THREAD_POOL_SIZE);
            System.out.println("✓ Server running on http://localhost:" + PORT);
            System.out.println("✓ Thread Pool: " + THREAD_POOL_SIZE + " threads");

            while (running) {
                Socket clientSocket = serverSocket.accept();
                long reqId = requestCount.incrementAndGet();
                threadPool.execute(new ClientHandler(clientSocket, reqId, this));
            }
        } catch (IOException e) {
            logger.severe("Server error: " + e.getMessage());
        }
    }

    public void stop() {
        running = false;
        try {
            if (serverSocket != null) serverSocket.close();
            threadPool.shutdown();
            logger.info("=== SERVER STOPPED ===");
        } catch (IOException e) {
            System.out.println("Stop error: " + e.getMessage());
        }
    }

    public void recordMetric(long responseTime) {
        totalResponseTime.addAndGet(responseTime);
    }

    public long getRequestCount() {
        return requestCount.get();
    }

    public long getAverageResponseTime() {
        long count = requestCount.get();
        return count > 0 ? totalResponseTime.get() / count : 0;
    }

    public static void main(String[] args) {
        WebServer server = new WebServer();
        server.start();

        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            System.out.println("\n✓ Shutting down gracefully...");
            server.stop();
        }));
    }
}