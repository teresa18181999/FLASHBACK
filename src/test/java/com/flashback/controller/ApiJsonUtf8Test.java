package com.flashback.controller;

import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ApiJsonUtf8Test {
    @Test
    void jsonDeclaresUtf8BeforeObtainingWriterAndPreservesUnicode() throws Exception {
        HttpServletResponse response = mock(HttpServletResponse.class);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        PrintWriter writer = new PrintWriter(new OutputStreamWriter(bytes, StandardCharsets.UTF_8));
        when(response.getWriter()).thenReturn(writer);

        ApiJson.write(response, 200, Map.of("name", "Lucía Núñez 📷"));
        writer.flush();

        var order = inOrder(response);
        order.verify(response).setCharacterEncoding("UTF-8");
        order.verify(response).setContentType("application/json;charset=UTF-8");
        order.verify(response).getWriter();
        assertEquals("Lucía Núñez 📷", ApiJson.mapper().readTree(bytes.toByteArray()).get("name").asText());
    }
}