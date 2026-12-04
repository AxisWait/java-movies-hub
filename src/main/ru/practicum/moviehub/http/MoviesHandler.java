package ru.practicum.moviehub.http;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonSyntaxException;
import com.sun.net.httpserver.HttpExchange;
import ru.practicum.moviehub.api.ErrorResponse;
import ru.practicum.moviehub.model.Movie;
import ru.practicum.moviehub.store.MoviesStore;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Year;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

public class MoviesHandler extends BaseHttpHandler {
    private final MoviesStore store;
    private final Gson gson;

    public MoviesHandler(MoviesStore store) {
        this.store = store;
        this.gson = new GsonBuilder().create();
    }

    @Override
    public void handle(HttpExchange ex) throws IOException {
        String method = ex.getRequestMethod();
        String path = ex.getRequestURI().getPath();
        String query = ex.getRequestURI().getQuery();

        try {
            if (path.equals("/movies")) {
                if (method.equalsIgnoreCase("GET")) {
                    handleGetAll(ex, query);
                } else if (method.equalsIgnoreCase("POST")) {
                    handlePost(ex);
                } else {
                    sendMethodNotAllowed(ex);
                }
            } else if (path.startsWith("/movies/")) {
                String idStr = path.substring("/movies/".length());
                if (method.equalsIgnoreCase("GET")) {
                    handleGetById(ex, idStr);
                } else if (method.equalsIgnoreCase("DELETE")) {
                    handleDelete(ex, idStr);
                } else {
                    sendMethodNotAllowed(ex);
                }
            } else {
                sendJson(ex, 404, gson.toJson(new ErrorResponse("Эндпоинт не найден")));
            }
        } catch (Exception e) {
            sendJson(ex, 500, gson.toJson(new ErrorResponse("Внутренняя ошибка сервера")));
        }
    }

    private void handleGetAll(HttpExchange ex, String query) throws IOException {
        List<Movie> movies = store.getAll();
        if (query != null && query.contains("year=")) {
            try {
                String yearStr = query.split("year=")[1].split("&")[0];
                int year = Integer.parseInt(yearStr);
                movies = movies.stream().filter(m -> m.getYear() == year).collect(Collectors.toList());
            } catch (NumberFormatException e) {
                sendJson(ex, 400, gson.toJson(new ErrorResponse("Некорректный параметр запроса — 'year'")));
                return;
            }
        }
        sendJson(ex, 200, gson.toJson(movies));
    }

    private void handlePost(HttpExchange ex) throws IOException {
        String contentType = ex.getRequestHeaders().getFirst("Content-Type");
        if (contentType == null || !contentType.toLowerCase().contains("application/json")) {
            sendJson(ex, 415, gson.toJson(new ErrorResponse("Unsupported Media Type")));
            return;
        }

        String body = readBody(ex.getRequestBody());
        Movie incoming;
        try {
            incoming = gson.fromJson(body, Movie.class);
        } catch (JsonSyntaxException e) {
            sendJson(ex, 422, gson.toJson(new ErrorResponse("Ошибка валидации", Collections.singletonList("Некорректный JSON"))));
            return;
        }

        List<String> errors = new java.util.ArrayList<>();
        if (incoming.getTitle() == null || incoming.getTitle().trim().isEmpty()) {
            errors.add("название не должно быть пустым");
        } else if (incoming.getTitle().length() > 100) {
            errors.add("название не должно превышать 100 символов");
        }
        int currentYear = Year.now().getValue();
        if (incoming.getYear() < 1888 || incoming.getYear() > currentYear + 1) {
            errors.add("год должен быть между 1888 и " + (currentYear + 1));
        }

        if (!errors.isEmpty()) {
            sendJson(ex, 422, gson.toJson(new ErrorResponse("Ошибка валидации", errors)));
            return;
        }

        Movie created = store.add(incoming.getTitle(), incoming.getYear());
        sendJson(ex, 201, gson.toJson(created));
    }

    private void handleGetById(HttpExchange ex, String idStr) throws IOException {
        try {
            int id = Integer.parseInt(idStr);
            Movie movie = store.getById(id);
            if (movie != null) {
                sendJson(ex, 200, gson.toJson(movie));
            } else {
                sendJson(ex, 404, gson.toJson(new ErrorResponse("Фильм не найден")));
            }
        } catch (NumberFormatException e) {
            sendJson(ex, 400, gson.toJson(new ErrorResponse("Некорректный ID")));
        }
    }

    private void handleDelete(HttpExchange ex, String idStr) throws IOException {
        try {
            int id = Integer.parseInt(idStr);
            if (store.delete(id)) {
                sendNoContent(ex); // 204
            } else {
                sendJson(ex, 404, gson.toJson(new ErrorResponse("Фильм не найден")));
            }
        } catch (NumberFormatException e) {
            sendJson(ex, 400, gson.toJson(new ErrorResponse("Некорректный ID")));
        }
    }

    private void sendMethodNotAllowed(HttpExchange ex) throws IOException {
        ex.getResponseHeaders().set("Allow", "GET, POST, DELETE");
        sendJson(ex, 405, gson.toJson(new ErrorResponse("Метод не поддерживается")));
    }

    private String readBody(InputStream is) throws IOException {
        return new String(is.readAllBytes(), StandardCharsets.UTF_8);
    }
}
