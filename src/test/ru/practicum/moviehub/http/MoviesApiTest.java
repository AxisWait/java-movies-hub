package ru.practicum.moviehub.http;

import com.google.gson.Gson;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import ru.practicum.moviehub.model.Movie;
import ru.practicum.moviehub.store.MoviesStore;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Year;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class MoviesApiTest {
    private static final String BASE = "http://localhost:8080";
    private static MoviesServer server;
    private static HttpClient client;
    private static final Gson gson = new Gson();

    @BeforeAll
    static void beforeAll() {
        server = new MoviesServer(new MoviesStore(), 8080);
        server.start();
        client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(2))
                .build();
    }

    @BeforeEach
    void beforeEach() {
        server.getStore().clear();
    }

    @AfterAll
    static void afterAll() {
        server.stop();
    }

    // 1. GET /movies
    @Test
    void getMovies_whenEmpty_returnsEmptyArray() throws Exception {
        HttpRequest req = HttpRequest.newBuilder().uri(URI.create(BASE + "/movies")).GET().build();
        HttpResponse<String> resp = client.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        assertEquals(200, resp.statusCode());
        assertEquals("application/json; charset=UTF-8", resp.headers().firstValue("Content-Type").orElse(""));
        assertEquals("[]", resp.body().trim());
    }

    @Test
    void getMovies_whenHasMovies_returnsMoviesList() throws Exception {
        server.getStore().add("Inception", 2010);
        HttpRequest req = HttpRequest.newBuilder().uri(URI.create(BASE + "/movies")).GET().build();
        HttpResponse<String> resp = client.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        assertEquals(200, resp.statusCode());
        List<Movie> movies = gson.fromJson(resp.body(), new ListOfMoviesTypeToken().getType());
        assertEquals(1, movies.size());
        assertEquals("Inception", movies.get(0).getTitle());
    }

    // 2. POST /movies
    @Test
    void postMovie_whenValid_returns201AndCreatedMovie() throws Exception {
        String jsonBody = "{\"title\": \"Interstellar\", \"year\": 2014}";
        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(BASE + "/movies"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(jsonBody))
                .build();
        HttpResponse<String> resp = client.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        assertEquals(201, resp.statusCode());
        Movie created = gson.fromJson(resp.body(), Movie.class);
        assertTrue(created.getId() > 0);
        assertEquals("Interstellar", created.getTitle());
    }

    @Test
    void postMovie_whenEmptyTitle_returns422() throws Exception {
        HttpResponse<String> resp = sendPost("{\"title\": \"\", \"year\": 2014}", "application/json");
        assertEquals(422, resp.statusCode());
        assertTrue(resp.body().contains("название не должно быть пустым"));
    }

    @Test
    void postMovie_whenTitleTooLong_returns422() throws Exception {
        String longTitle = "A".repeat(101);
        HttpResponse<String> resp = sendPost("{\"title\": \"" + longTitle + "\", \"year\": 2014}", "application/json");
        assertEquals(422, resp.statusCode());
        assertTrue(resp.body().contains("название не должно превышать 100 символов"));
    }

    @Test
    void postMovie_whenInvalidYear_returns422() throws Exception {
        int nextYear = Year.now().getValue() + 1;
        HttpResponse<String> resp1 = sendPost("{\"title\": \"Old\", \"year\": 1887}", "application/json");
        assertEquals(422, resp1.statusCode());

        HttpResponse<String> resp2 = sendPost("{\"title\": \"Future\", \"year\": " + (nextYear + 1) + "}", "application/json");
        assertEquals(422, resp2.statusCode());
    }

    @Test
    void postMovie_whenWrongContentType_returns415() throws Exception {
        HttpResponse<String> resp = sendPost("{\"title\": \"Test\", \"year\": 2000}", "text/plain");
        assertEquals(415, resp.statusCode());
    }

    @Test
    void postMovie_whenInvalidJson_returns422() throws Exception {
        HttpResponse<String> resp = sendPost("{\"title\": \"Test\", year: 2000", "application/json");
        assertEquals(422, resp.statusCode());
    }

    // 3. GET /movies/{id}
    @Test
    void getMovieById_whenExists_returnsMovie() throws Exception {
        Movie m = server.getStore().add("Matrix", 1999);
        HttpRequest req = HttpRequest.newBuilder().uri(URI.create(BASE + "/movies/" + m.getId())).GET().build();
        HttpResponse<String> resp = client.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        assertEquals(200, resp.statusCode());
        Movie found = gson.fromJson(resp.body(), Movie.class);
        assertEquals("Matrix", found.getTitle());
    }

    @Test
    void getMovieById_whenNotFound_returns404() throws Exception {
        HttpRequest req = HttpRequest.newBuilder().uri(URI.create(BASE + "/movies/999")).GET().build();
        HttpResponse<String> resp = client.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        assertEquals(404, resp.statusCode());
        assertTrue(resp.body().contains("Фильм не найден"));
    }

    @Test
    void getMovieById_whenIdNotNumber_returns400() throws Exception {
        HttpRequest req = HttpRequest.newBuilder().uri(URI.create(BASE + "/movies/abc")).GET().build();
        HttpResponse<String> resp = client.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        assertEquals(400, resp.statusCode());
        assertTrue(resp.body().contains("Некорректный ID"));
    }

    // 4. DELETE /movies/{id}
    @Test
    void deleteMovie_whenExists_returns204() throws Exception {
        Movie m = server.getStore().add("ToDelete", 2000);
        HttpRequest req = HttpRequest.newBuilder().uri(URI.create(BASE + "/movies/" + m.getId())).DELETE().build();
        HttpResponse<String> resp = client.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        assertEquals(204, resp.statusCode());
        assertNull(server.getStore().getById(m.getId()));
    }

    @Test
    void deleteMovie_whenNotFound_returns404() throws Exception {
        HttpRequest req = HttpRequest.newBuilder().uri(URI.create(BASE + "/movies/999")).DELETE().build();
        HttpResponse<String> resp = client.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        assertEquals(404, resp.statusCode());
    }

    @Test
    void deleteMovie_whenIdNotNumber_returns400() throws Exception {
        HttpRequest req = HttpRequest.newBuilder().uri(URI.create(BASE + "/movies/abc")).DELETE().build();
        HttpResponse<String> resp = client.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        assertEquals(400, resp.statusCode());
    }

    // 5. GET /movies?year=YYYY
    @Test
    void getMoviesByYear_whenMatches_returnsList() throws Exception {
        server.getStore().add("Movie 2020", 2020);
        server.getStore().add("Another 2020", 2020);
        server.getStore().add("Movie 2021", 2021);

        HttpRequest req = HttpRequest.newBuilder().uri(URI.create(BASE + "/movies?year=2020")).GET().build();
        HttpResponse<String> resp = client.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        assertEquals(200, resp.statusCode());
        List<Movie> movies = gson.fromJson(resp.body(), new ListOfMoviesTypeToken().getType());
        assertEquals(2, movies.size());
    }

    @Test
    void getMoviesByYear_whenNoMatches_returnsEmptyList() throws Exception {
        server.getStore().add("Movie 2020", 2020);
        HttpRequest req = HttpRequest.newBuilder().uri(URI.create(BASE + "/movies?year=1999")).GET().build();
        HttpResponse<String> resp = client.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        assertEquals(200, resp.statusCode());
        assertEquals("[]", resp.body().trim());
    }

    @Test
    void getMoviesByYear_whenYearNotNumber_returns400() throws Exception {
        HttpRequest req = HttpRequest.newBuilder().uri(URI.create(BASE + "/movies?year=abc")).GET().build();
        HttpResponse<String> resp = client.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        assertEquals(400, resp.statusCode());
        assertTrue(resp.body().contains("Некорректный параметр запроса"));
    }

    // 6. Общие проверки
    @Test
    void unsupportedMethod_returns405() throws Exception {
        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(BASE + "/movies"))
                .PUT(HttpRequest.BodyPublishers.ofString("{}"))
                .build();
        HttpResponse<String> resp = client.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        assertEquals(405, resp.statusCode());
    }

    // Вспомогательные методы
    private HttpResponse<String> sendPost(String body, String contentType) throws Exception {
        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(BASE + "/movies"))
                .header("Content-Type", contentType)
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        return client.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }
}