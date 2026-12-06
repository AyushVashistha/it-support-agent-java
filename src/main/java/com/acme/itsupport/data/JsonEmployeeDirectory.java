package com.acme.itsupport.data;

import com.acme.itsupport.common.Json;
import com.acme.itsupport.domain.Employee;
import com.fasterxml.jackson.core.type.TypeReference;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

/** Employee directory read once from a JSON file. */
public class JsonEmployeeDirectory implements EmployeeDirectory {

    private final List<Employee> employees;

    public JsonEmployeeDirectory(Path file) {
        try {
            this.employees = Json.MAPPER.readValue(file.toFile(), new TypeReference<List<Employee>>() { });
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read employee directory " + file, e);
        }
    }

    @Override
    public Optional<Employee> findById(String employeeId) {
        return employees.stream()
                .filter(e -> e.employeeId().equalsIgnoreCase(employeeId))
                .findFirst();
    }
}
