package com.example.tasktracker.export;

import com.example.tasktracker.model.Task;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.stream.Collectors;

@Component
public class CsvWriter {

    public String write(List<Task> tasks) {
        StringBuilder csv = new StringBuilder();

        csv.append("id;title;description;status;priority;due_at;tags\r\n");

        for (Task task : tasks) {

            String tags = task.getTags() == null
                    ? ""
                    : task.getTags().stream()
                    .sorted()
                    .collect(Collectors.joining(", "));

            csv.append(cell(String.valueOf(task.getId()))).append(";")
                    .append(cell(task.getTitle())).append(";")
                    .append(cell(task.getDescription())).append(";")
                    .append(cell(task.getStatus().name())).append(";")
                    .append(cell(task.getPriority().name())).append(";")
                    .append(cell(task.getDueAt() == null
                            ? null : task.getDueAt().toString())).append(";")
                    .append(cell(tags))
                    .append("\r\n");
        }

        return csv.toString();
    }

    private String cell(String value) {
        if (value == null) {
            return "";
        }

        String safe = !value.isEmpty()
                && "=+-@\t\r".indexOf(value.charAt(0)) >= 0
                ? "'" + value : value;

        return "\"" + safe.replace("\"", "\"\"") + "\"";
    }
}