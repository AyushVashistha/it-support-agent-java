package com.acme.itsupport.domain;

import java.io.Serializable;

public record Employee(String employeeId, String name, String email, String department, String location)
        implements Serializable {
}
