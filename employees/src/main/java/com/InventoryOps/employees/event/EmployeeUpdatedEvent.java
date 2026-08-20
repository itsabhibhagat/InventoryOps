package com.InventoryOps.employees.event;

import lombok.Getter;
import org.springframework.context.ApplicationEvent;
import java.time.LocalDate;

@Getter
public class EmployeeUpdatedEvent extends ApplicationEvent {
    private final String employeeId;
    private final String firstName;
    private final String lastName;
    private final String department;
    private final String jobTitle;
    private final String workLocation;
    private final LocalDate joiningDate;
    private final String panCardNumber;
    private final String pfNumber;
    private final String pfUan;
    private final String bankAccountNumber;
    private final String bankName;
    private final String ifscCode;

    public EmployeeUpdatedEvent(Object source, String employeeId, String firstName,
            String lastName, String department, String jobTitle, String workLocation,
            LocalDate joiningDate, String panCardNumber, String pfNumber, String pfUan,
            String bankAccountNumber, String bankName, String ifscCode) {
        super(source);
        this.employeeId = employeeId;
        this.firstName = firstName;
        this.lastName = lastName;
        this.department = department;
        this.jobTitle = jobTitle;
        this.workLocation = workLocation;
        this.joiningDate = joiningDate;
        this.panCardNumber = panCardNumber;
        this.pfNumber = pfNumber;
        this.pfUan = pfUan;
        this.bankAccountNumber = bankAccountNumber;
        this.bankName = bankName;
        this.ifscCode = ifscCode;
    }
}
