package com.InventoryOps.employees.event;

import lombok.Getter;
import org.springframework.context.ApplicationEvent;
import java.time.LocalDate;

@Getter
public class EmployeeDeactivatedEvent extends ApplicationEvent {
    private final String employeeId;
    private final LocalDate deactivationDate;

    public EmployeeDeactivatedEvent(Object source, String employeeId, LocalDate deactivationDate) {
        super(source);
        this.employeeId = employeeId;
        this.deactivationDate = deactivationDate;
    }
}
