package ru.x5.practice.fleet.imports;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
public class ImportController {
    private final ImportService service;

    public ImportController(ImportService service) {
        this.service = service;
    }

    @PostMapping("/import/{dataset}")
    public ImportService.Result upload(@PathVariable("dataset") String name,
            @RequestParam(name = "file", required = false) MultipartFile file) throws IOException {
        Dataset dataset = Dataset.named(name);
        if (file == null) {
            throw new FileProblem("FILE_REQUIRED", "Прикрепите CSV в поле file");
        }
        String text;
        try {
            text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(file.getBytes())).toString();
        } catch (CharacterCodingException e) {
            throw new FileProblem("INVALID_ENCODING", "Файл должен быть в кодировке UTF-8");
        }
        if (text.startsWith("\uFEFF")) {
            text = text.substring(1);
        }
        if (text.isBlank()) {
            throw new FileProblem("EMPTY_FILE", "Файл пуст");
        }
        return service.load(dataset, text);
    }

    @ExceptionHandler(FileProblem.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    Map<String, Object> fileError(FileProblem problem) {
        return Map.of("error", Map.of("code", problem.code, "message", problem.getMessage()));
    }
}

class FileProblem extends RuntimeException {
    final String code;

    FileProblem(String code, String message) {
        super(message);
        this.code = code;
    }
}
