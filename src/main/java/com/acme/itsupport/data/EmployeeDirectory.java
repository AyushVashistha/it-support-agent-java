package com.acme.itsupport.data;

import com.acme.itsupport.domain.Employee;

import java.util.Optional;

public interface EmployeeDirectory {

    Optional<Employee> findById(String employeeId);
}
