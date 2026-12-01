package com.example.tasktracker.exception;

public class StaleTaskException extends RuntimeException{

    public StaleTaskException(){
        super("Задача была изменена. Получите актуальную версию.");
    }
}
