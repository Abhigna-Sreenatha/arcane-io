import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.logging.*;

public class ClientHandler implements Runnable {
    private Socket socket;
    private long requestId;
    private long startTime;
    private static final Logger logger = Logger.getLogger(ClientHandler.class.getName());
    private WebServer server;

    public ClientHandler(Socket socket, long requestId, WebServer server) {
        this.socket = socket;
        this.requestId = requestId;
        this.server = server;
        this.startTime = System.currentTimeMillis();
    }

    @Override
    public void run() {
        try {
            BufferedReader reader = new BufferedReader(new InputStreamReader(socket.getInputStream()));
            String requestLine = reader.readLine();

            if (requestLine == null) {
                socket.close();
                return;
            }

            String[] parts = requestLine.split(" ");
            if (parts.length < 2) {
                socket.close();
                return;
            }

            String method = parts[0];
            String path = parts[1];

            logger.info("REQ-" + requestId + " | " + method + " " + path);

            // Only allow GET requests
            if (!method.equals("GET")) {
                HttpResponse response = new HttpResponse(405, "Method Not Allowed", 
                    "<h1>405 - Only GET requests supported</h1>");
                sendResponse(response);
                logger.warning("REQ-" + requestId + " | Method not allowed: " + method);
                return;
            }

            HttpResponse response = routeRequest(path);
            sendResponse(response);

            long duration = System.currentTimeMillis() - startTime;
            server.recordMetric(duration);
            logger.info("REQ-" + requestId + " | Completed in " + duration + "ms");

            reader.close();
        } catch (Exception e) {
            logger.warning("REQ-" + requestId + " | Error: " + e.getMessage());
        } finally {
            try {
                socket.close();
            } catch (IOException e) {
                System.out.println("Close error: " + e.getMessage());
            }
        }
    }

    private HttpResponse routeRequest(String path) {
        // Route: / → index.html
        if (path.equals("/") || path.equals("/index.html")) {
            return serveFile("index.html", "text/html");
        }

        // Route: /api/stats → JSON stats (LIVE DATA)
        if (path.equals("/api/stats")) {
            String stats = String.format(
                "{\"requests\": %d, \"avgResponseTime\": %d, \"threads\": 20, \"port\": 8080, \"uptime\": \"%s\"}",
                server.getRequestCount(),
                server.getAverageResponseTime(),
                LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"))
            );
            return new HttpResponse(200, "application/json", stats);
        }

        // Route: /api/health → Health check
        if (path.equals("/api/health")) {
            return new HttpResponse(200, "application/json", 
                "{\"status\": \"healthy\", \"timestamp\": \"" + 
                LocalDateTime.now().format(DateTimeFormatter.ISO_TIME) + "\"}");
        }

        // Route: /static/* → serve static files
        if (path.startsWith("/static/")) {
            String filePath = path.substring(1);
            return serveFile(filePath, getMimeType(filePath));
        }

        // Default: 404
        return new HttpResponse(404, "Not Found", 
            "<h1>404 - Page not found</h1><p>Path: " + path + "</p>");
    }

    private HttpResponse serveFile(String filePath, String mimeType) {
        try {
            byte[] content = Files.readAllBytes(Paths.get(filePath));
            return new HttpResponse(200, mimeType, new String(content));
        } catch (NoSuchFileException e) {
            logger.warning("File not found: " + filePath);
            return new HttpResponse(404, "Not Found", 
                "<h1>404 - File not found: " + filePath + "</h1>");
        } catch (IOException e) {
            logger.severe("Error reading file " + filePath + ": " + e.getMessage());
            return new HttpResponse(500, "Internal Server Error", 
                "<h1>500 - Server Error</h1><p>" + e.getMessage() + "</p>");
        }
    }

    private String getMimeType(String filePath) {
        if (filePath.endsWith(".html")) return "text/html";
        if (filePath.endsWith(".css")) return "text/css";
        if (filePath.endsWith(".js")) return "application/javascript";
        if (filePath.endsWith(".json")) return "application/json";
        if (filePath.endsWith(".png")) return "image/png";
        if (filePath.endsWith(".jpg") || filePath.endsWith(".jpeg")) return "image/jpeg";
        if (filePath.endsWith(".gif")) return "image/gif";
        if (filePath.endsWith(".svg")) return "image/svg+xml";
        return "text/plain";
    }

    private void sendResponse(HttpResponse response) throws IOException {
        DataOutputStream out = new DataOutputStream(socket.getOutputStream());
        out.writeBytes("HTTP/1.1 " + response.statusCode + " " + response.statusMessage + "\r\n");
        out.writeBytes("Content-Type: " + response.contentType + "; charset=UTF-8\r\n");
        out.writeBytes("Content-Length: " + response.body.getBytes().length + "\r\n");
        out.writeBytes("Connection: close\r\n");
        out.writeBytes("Server: ARCANE-IO/2.0\r\n");
        out.writeBytes("Date: " + LocalDateTime.now().format(DateTimeFormatter.RFC_1123_DATE_TIME) + "\r\n");
        out.writeBytes("\r\n");
        out.writeBytes(response.body);
        out.flush();
    }

    private static class HttpResponse {
        int statusCode;
        String statusMessage;
        String contentType;
        String body;

        HttpResponse(int statusCode, String contentType, String body) {
            this.statusCode = statusCode;
            this.contentType = contentType;
            this.body = body;
            this.statusMessage = getStatusMessage(statusCode);
        }

        private String getStatusMessage(int code) {
            switch (code) {
                case 200: return "OK";
                case 404: return "Not Found";
                case 405: return "Method Not Allowed";
                case 500: return "Internal Server Error";
                default: return "Unknown";
            }
        }
    }
}