import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

public class QuizCraftServer {
    private static final int PORT = 8080;
    private static final Map<String, List<Question>> QUIZZES = new ConcurrentHashMap<>();
    private static final Map<String, QuizSession> SESSIONS = new ConcurrentHashMap<>();
    private static final AtomicInteger SESSION_COUNTER = new AtomicInteger(1);

    static class Question {
        final String id;
        final String topic;
        final String prompt;
        final List<String> options;
        final int correctIndex;

        Question(String id, String topic, String prompt, List<String> options, int correctIndex) {
            this.id = id;
            this.topic = topic;
            this.prompt = prompt;
            this.options = options;
            this.correctIndex = correctIndex;
        }
    }

    static class QuizSession {
        final String sessionId;
        final String participant;
        final String topic;
        final int totalQuestions;
        int currentIndex = 0;
        int score = 0;
        final List<Map<String, Object>> history = new ArrayList<>();

        QuizSession(String sessionId, String participant, String topic, int totalQuestions) {
            this.sessionId = sessionId;
            this.participant = participant;
            this.topic = topic;
            this.totalQuestions = totalQuestions;
        }
    }

    public static void main(String[] args) throws IOException {
        seedDefaultQuizzes();
        HttpServer server = HttpServer.create(new InetSocketAddress(PORT), 0);
        server.createContext("/", new StaticFileHandler(Paths.get("web")));
        server.createContext("/api/health", new HealthHandler());
        server.createContext("/api/quizzes", new QuizzesHandler());
        server.createContext("/api/session/start", new StartSessionHandler());
        server.createContext("/api/session/answer", new AnswerHandler());
        server.setExecutor(null);
        System.out.println("QuizCraft Review 2 Server running on http://localhost:" + PORT);
        server.start();
    }

    private static void seedDefaultQuizzes() {
        List<Question> javaWeb = Arrays.asList(
            new Question("JW-1", "Java Web",
                "Which HTTP status code indicates a resource was successfully created?",
                Arrays.asList("200 OK", "201 Created", "204 No Content", "400 Bad Request"), 1),
            new Question("JW-2", "Java Web",
                "Which interface represents an incoming HTTP request in Java web applications?",
                Arrays.asList("HttpServletResponse", "HttpServletRequest", "FilterChain", "ServletContext"), 1),
            new Question("JW-3", "Java Web",
                "What is a primary benefit of stateless REST/JSON APIs in web backends?",
                Arrays.asList("Eliminates TLS encryption", "Simplifies horizontal scaling", "Disables browser caching", "Replaces SQL databases"), 1),
            new Question("JW-4", "Java Web",
                "Which content type header indicates a JSON payload?",
                Arrays.asList("text/plain", "application/json", "application/xml", "multipart/form-data"), 1)
        );
        QUIZZES.put("Java Web", javaWeb);

        List<Question> oop = Arrays.asList(
            new Question("OOP-1", "OOP & Design",
                "Which principle restricts direct access to an object's internal state?",
                Arrays.asList("Polymorphism", "Encapsulation", "Inheritance", "Abstraction"), 1),
            new Question("OOP-2", "OOP & Design",
                "Which collection allows thread-safe concurrent reads and writes in Java?",
                Arrays.asList("HashMap", "ArrayList", "ConcurrentHashMap", "TreeSet"), 2),
            new Question("OOP-3", "OOP & Design",
                "What does composition favor over deep inheritance hierarchies?",
                Arrays.asList("Tight coupling", "Flexible runtime behavior", "Global mutable state", "Duplicate code"), 1)
        );
        QUIZZES.put("OOP & Design", oop);
    }

    static class StaticFileHandler implements HttpHandler {
        private final Path webRoot;
        StaticFileHandler(Path webRoot) { this.webRoot = webRoot; }

        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
                sendJson(exchange, 405, "{\"error\":\"Method Not Allowed\"}");
                return;
            }
            String rawPath = exchange.getRequestURI().getPath();
            String relPath = "/".equals(rawPath) ? "index.html" : rawPath.replaceFirst("^/+", "");
            Path resolved = webRoot.resolve(relPath).normalize();
            if (!resolved.startsWith(webRoot) || !Files.exists(resolved) || Files.isDirectory(resolved)) {
                sendJson(exchange, 404, "{\"error\":\"Not Found\"}");
                return;
            }
            byte[] bytes = Files.readAllBytes(resolved);
            exchange.getResponseHeaders().set("Content-Type", contentTypeFor(resolved.toString()));
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) { os.write(bytes); }
        }

        private String contentTypeFor(String file) {
            if (file.endsWith(".html")) return "text/html; charset=utf-8";
            if (file.endsWith(".css")) return "text/css; charset=utf-8";
            if (file.endsWith(".js")) return "application/javascript; charset=utf-8";
            return "application/octet-stream";
        }
    }

    static class HealthHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            sendJson(exchange, 200, "{\"status\":\"ok\",\"review\":\"Review 2\",\"topics\":" + QUIZZES.size() + "}");
        }
    }

    static class QuizzesHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            List<String> topics = new ArrayList<>(QUIZZES.keySet());
            Collections.sort(topics);
            StringBuilder sb = new StringBuilder("{\"topics\":[");
            for (int i = 0; i < topics.size(); i++) {
                if (i > 0) sb.append(",");
                String t = topics.get(i);
                sb.append("{\"name\":\"").append(escape(t)).append("\",\"questionCount\":").append(QUIZZES.get(t).size()).append("}");
            }
            sb.append("]}");
            sendJson(exchange, 200, sb.toString());
        }
    }

    static class StartSessionHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
                sendJson(exchange, 405, "{\"error\":\"Use POST\"}");
                return;
            }
            String body = readBody(exchange.getRequestBody());
            Map<String, String> params = parseSimpleJson(body);
            String participant = params.getOrDefault("participant", "Student").trim();
            if (participant.isEmpty()) participant = "Student";
            String topic = params.getOrDefault("topic", "Java Web").trim();
            List<Question> pool = QUIZZES.getOrDefault(topic, QUIZZES.get("Java Web"));
            String sid = "SES-" + SESSION_COUNTER.getAndIncrement();
            QuizSession session = new QuizSession(sid, participant, topic, pool.size());
            SESSIONS.put(sid, session);
            Question first = pool.get(0);
            sendJson(exchange, 200, buildQuestionPayload(session, first, false, null));
        }
    }

    static class AnswerHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
                sendJson(exchange, 405, "{\"error\":\"Use POST\"}");
                return;
            }
            String body = readBody(exchange.getRequestBody());
            Map<String, String> params = parseSimpleJson(body);
            String sid = params.getOrDefault("sessionId", "");
            QuizSession session = SESSIONS.get(sid);
            if (session == null) {
                sendJson(exchange, 404, "{\"error\":\"Session not found\"}");
                return;
            }
            List<Question> pool = QUIZZES.get(session.topic);
            if (session.currentIndex >= pool.size()) {
                sendJson(exchange, 200, buildCompletedPayload(session, null));
                return;
            }
            int selected = -1;
            try { selected = Integer.parseInt(params.getOrDefault("selectedIndex", "-1")); } catch (NumberFormatException ignored) {}

            Question current = pool.get(session.currentIndex);
            boolean isCorrect = (selected == current.correctIndex);
            if (isCorrect) session.score++;

            Map<String, Object> record = new LinkedHashMap<>();
            record.put("questionId", current.id);
            record.put("prompt", current.prompt);
            record.put("selectedIndex", selected);
            record.put("correctIndex", current.correctIndex);
            record.put("correct", isCorrect);
            session.history.add(record);
            session.currentIndex++;

            Map<String, Object> lastFeedback = new LinkedHashMap<>();
            lastFeedback.put("correct", isCorrect);
            lastFeedback.put("correctIndex", current.correctIndex);
            lastFeedback.put("correctOption", current.options.get(current.correctIndex));

            if (session.currentIndex < pool.size()) {
                sendJson(exchange, 200, buildQuestionPayload(session, pool.get(session.currentIndex), true, lastFeedback));
            } else {
                sendJson(exchange, 200, buildCompletedPayload(session, lastFeedback));
            }
        }
    }

    private static String buildQuestionPayload(QuizSession s, Question q, boolean hasFeedback, Map<String, Object> fb) {
        StringBuilder sb = new StringBuilder("{");
        sb.append("\"completed\":false,");
        sb.append("\"sessionId\":\"").append(escape(s.sessionId)).append("\",");
        sb.append("\"participant\":\"").append(escape(s.participant)).append("\",");
        sb.append("\"topic\":\"").append(escape(s.topic)).append("\",");
        sb.append("\"questionNumber\":").append(s.currentIndex + 1).append(",");
        sb.append("\"totalQuestions\":").append(s.totalQuestions).append(",");
        sb.append("\"score\":").append(s.score).append(",");
        sb.append("\"question\":{\"id\":\"").append(escape(q.id)).append("\",\"prompt\":\"").append(escape(q.prompt)).append("\",\"options\":[");
        for (int i = 0; i < q.options.size(); i++) {
            if (i > 0) sb.append(",");
            sb.append("\"").append(escape(q.options.get(i))).append("\"");
        }
        sb.append("]}");
        if (hasFeedback && fb != null) {
            sb.append(",\"feedback\":{\"correct\":").append(fb.get("correct")).append(",\"correctIndex\":").append(fb.get("correctIndex")).append(",\"correctOption\":\"").append(escape(String.valueOf(fb.get("correctOption")))).append("\"}");
        }
        sb.append("}");
        return sb.toString();
    }

    private static String buildCompletedPayload(QuizSession s, Map<String, Object> fb) {
        double pct = s.totalQuestions > 0 ? (s.score * 100.0 / s.totalQuestions) : 0.0;
        StringBuilder sb = new StringBuilder("{");
        sb.append("\"completed\":true,");
        sb.append("\"sessionId\":\"").append(escape(s.sessionId)).append("\",");
        sb.append("\"participant\":\"").append(escape(s.participant)).append("\",");
        sb.append("\"topic\":\"").append(escape(s.topic)).append("\",");
        sb.append("\"score\":").append(s.score).append(",");
        sb.append("\"totalQuestions\":").append(s.totalQuestions).append(",");
        sb.append("\"percentage\":").append(String.format(Locale.US, "%.1f", pct));
        if (fb != null) {
            sb.append(",\"feedback\":{\"correct\":").append(fb.get("correct")).append(",\"correctIndex\":").append(fb.get("correctIndex")).append(",\"correctOption\":\"").append(escape(String.valueOf(fb.get("correctOption")))).append("\"}");
        }
        sb.append(",\"history\":[");
        for (int i = 0; i < s.history.size(); i++) {
            if (i > 0) sb.append(",");
            Map<String, Object> h = s.history.get(i);
            sb.append("{\"questionId\":\"").append(escape(String.valueOf(h.get("questionId")))).append("\",");
            sb.append("\"prompt\":\"").append(escape(String.valueOf(h.get("prompt")))).append("\",");
            sb.append("\"correct\":").append(h.get("correct")).append("}");
        }
        sb.append("]}");
        return sb.toString();
    }

    private static String readBody(InputStream is) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        byte[] buf = new byte[2048];
        int n;
        while ((n = is.read(buf)) != -1) baos.write(buf, 0, n);
        return baos.toString(StandardCharsets.UTF_8);
    }

    private static Map<String, String> parseSimpleJson(String json) {
        Map<String, String> map = new HashMap<>();
        if (json == null || json.isBlank()) return map;
        String cleaned = json.trim();
        if (cleaned.startsWith("{")) cleaned = cleaned.substring(1);
        if (cleaned.endsWith("}")) cleaned = cleaned.substring(0, cleaned.length() - 1);
        for (String part : cleaned.split(",")) {
            int idx = part.indexOf(':');
            if (idx > 0) {
                String k = part.substring(0, idx).trim().replaceAll("^\"|\"$", "");
                String v = part.substring(idx + 1).trim().replaceAll("^\"|\"$", "");
                map.put(k, v);
            }
        }
        return map;
    }

    private static void sendJson(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) { os.write(bytes); }
    }

    private static String escape(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "");
    }
}
