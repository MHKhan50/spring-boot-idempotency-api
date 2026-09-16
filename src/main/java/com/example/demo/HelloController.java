package com.example.demo;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class HelloController {

    @GetMapping("/hello")
    public String sayHello() {
        return "Hello! My first Spring Boot REST API is running successfully.";
    }

    @GetMapping("/greet/{name}")
    public String greetUser(@PathVariable String name) {
        return "Hello, " + name + "! Welcome to Spring Boot.";
    }

    @GetMapping("/search")
    public String searchItem(@RequestParam(value = "query", defaultValue = "Spring Boot") String query) {
        return "You searched for: " + query;
    }
}