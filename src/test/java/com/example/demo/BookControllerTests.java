package com.example.demo;

import com.example.demo.db.Book;
import com.example.demo.db.BookRepository;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.test.web.servlet.MockMvc;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class BookControllerTests {
    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private BookRepository bookRepository;

    static MockWebServer server;

    @BeforeAll
    static void startServer() throws IOException {
        server = new MockWebServer();
        server.start();
    }

    @AfterAll
    static void stopServer() throws IOException {
        server.shutdown();
    }

    @DynamicPropertySource
    static void registerProps(DynamicPropertyRegistry registry) {
        registry.add("google.books.base-url", () -> server.url("/").toString());
    }

    @BeforeEach
    void setup() {
        bookRepository.deleteAll();
        bookRepository.save(new Book("lRtdEAAAQBAJ", "Spring in Action", "Craig Walls"));
        bookRepository.save(new Book("12muzgEACAAJ", "Effective Java", "Joshua Bloch"));
    }

    @Test
    void testGetAllBooks() throws Exception {
        mockMvc.perform(get("/books"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].title").value("Spring in Action"))
            .andExpect(jsonPath("$[1].title").value("Effective Java"));
    }

    @Test
    void testGoogleSearchEndpoint() throws Exception {
        Path path = Paths.get("src", "test", "resources", "effectivejava.json");
        String body = Files.readString(path);
        server.enqueue(new MockResponse()
                .setResponseCode(200)
                .addHeader("Content-Type", "application/json")
                .setBody(body));

        mockMvc.perform(get("/google").param("q", "effective+java"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.kind").value("books#volumes"))
            .andExpect(jsonPath("$.totalItems").value(2))
            .andExpect(jsonPath("$.items[0].volumeInfo.title").value("Effective Java"));
    }

    @Test
    void testAddBookFromGoogle_happyPath() throws Exception {
        Path path = Paths.get("src", "test", "resources", "volume_ka2VUBqHiWkC.json");
        String body = Files.readString(path);
        server.enqueue(new MockResponse()
                .setResponseCode(200)
                .addHeader("Content-Type", "application/json")
                .setBody(body));

        mockMvc.perform(post("/books/ka2VUBqHiWkC"))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.id").value("ka2VUBqHiWkC"))
            .andExpect(jsonPath("$.title").value("Effective Java"))
            .andExpect(jsonPath("$.author").value("Joshua Bloch"))
            .andExpect(jsonPath("$.pageCount").value(375));

        // Verify it was persisted
        assertThat(bookRepository.findById("ka2VUBqHiWkC")).isPresent();
        Book saved = bookRepository.findById("ka2VUBqHiWkC").get();
        assertThat(saved.getTitle()).isEqualTo("Effective Java");
        assertThat(saved.getAuthor()).isEqualTo("Joshua Bloch");
        assertThat(saved.getPageCount()).isEqualTo(375);
    }

    @Test
    void testAddBookFromGoogle_invalidId_returns400() throws Exception {
        server.enqueue(new MockResponse()
                .setResponseCode(404)
                .addHeader("Content-Type", "application/json")
                .setBody("{\"error\":{\"code\":404,\"message\":\"Not found\"}}"));

        mockMvc.perform(post("/books/invalidVolumeId"))
            .andExpect(status().isBadRequest());

        // Verify nothing was persisted
        assertThat(bookRepository.findById("invalidVolumeId")).isEmpty();
    }

    @Test
    void testAddBookFromGoogle_missingVolumeInfo_returns400() throws Exception {
        // Volume response with null volumeInfo fields
        server.enqueue(new MockResponse()
                .setResponseCode(200)
                .addHeader("Content-Type", "application/json")
                .setBody("{\"id\":\"abc123\"}"));

        mockMvc.perform(post("/books/abc123"))
            .andExpect(status().isBadRequest());

        // Verify nothing was persisted
        assertThat(bookRepository.findById("abc123")).isEmpty();
    }
}
