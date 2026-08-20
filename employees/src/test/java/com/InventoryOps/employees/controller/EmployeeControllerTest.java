package com.InventoryOps.employees.controller;

import com.InventoryOps.employees.dto.EmployeeCreateRequest;
import com.InventoryOps.employees.dto.EmployeeResponse;
import com.InventoryOps.employees.dto.EmployeeUpdateRequest;
import com.InventoryOps.employees.enums.Department;
import com.InventoryOps.employees.enums.EmploymentStatus;
import com.InventoryOps.employees.exception.DuplicateAadharException;
import com.InventoryOps.employees.exception.EmployeeNotFoundException;
import com.InventoryOps.employees.service.EmployeeService;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(EmployeeController.class)
@ActiveProfiles("test")
class EmployeeControllerTest {

    @Autowired
    private MockMvc mockMvc;

    private ObjectMapper objectMapper;

    @MockitoBean
    private EmployeeService employeeService;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());
    }

    @Test
    void createEmployee_returns201() throws Exception {
        EmployeeCreateRequest req = new EmployeeCreateRequest(
                "First", null, "Last", null, null, null, null, null, null, null, "123", "PAN123", "PF123", "UAN123", null, null, null, null
        );
        EmployeeResponse res = new EmployeeResponse(1L, "EMP-1", "First", null, "Last", null, null, null, null, null, null, null, "123", "PAN123", "PF123", "UAN123", null, null, null, null, null, null, null);
        
        when(employeeService.createEmployee(any())).thenReturn(res);

        mockMvc.perform(post("/api/v1/employees")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.employeeId").value("EMP-1"));
    }

    @Test
    void createEmployee_missingFirstName_returns400() throws Exception {
        EmployeeCreateRequest req = new EmployeeCreateRequest(
                "", null, "Last", null, null, null, null, null, null, null, "123", "PAN123", "PF123", "UAN123", null, null, null, null
        );
        mockMvc.perform(post("/api/v1/employees")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void createEmployee_missingAadhar_returns400() throws Exception {
        EmployeeCreateRequest req = new EmployeeCreateRequest(
                "First", null, "Last", null, null, null, null, null, null, null, "", "PAN123", "PF123", "UAN123", null, null, null, null
        );
        mockMvc.perform(post("/api/v1/employees")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void createEmployee_duplicateAadhar_returns409() throws Exception {
        EmployeeCreateRequest req = new EmployeeCreateRequest(
                "First", null, "Last", null, null, null, null, null, null, null, "123", "PAN123", "PF123", "UAN123", null, null, null, null
        );
        when(employeeService.createEmployee(any())).thenThrow(new DuplicateAadharException("123"));

        mockMvc.perform(post("/api/v1/employees")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isConflict());
    }

    @Test
    void getEmployee_returns200() throws Exception {
        EmployeeResponse res = new EmployeeResponse(1L, "EMP-1", "First", null, "Last", null, null, null, null, null, null, null, "123", "PAN123", "PF123", "UAN123", null, null, null, null, null, null, null);
        when(employeeService.getEmployeeByEmployeeId("EMP-1")).thenReturn(res);

        mockMvc.perform(get("/api/v1/employees/EMP-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.employeeId").value("EMP-1"));
    }

    @Test
    void getEmployee_notFound_returns404() throws Exception {
        when(employeeService.getEmployeeByEmployeeId("EMP-999")).thenThrow(new EmployeeNotFoundException("EMP-999"));
        mockMvc.perform(get("/api/v1/employees/EMP-999"))
                .andExpect(status().isNotFound());
    }

    @Test
    void patchEmployee_returns200() throws Exception {
        EmployeeUpdateRequest req = new EmployeeUpdateRequest("New", null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null);
        EmployeeResponse res = new EmployeeResponse(1L, "EMP-1", "New", null, "Last", null, null, null, null, null, null, null, "123", "PAN123", "PF123", "UAN123", null, null, null, null, null, null, null);
        
        when(employeeService.updateEmployee(eq("EMP-1"), any())).thenReturn(res);

        mockMvc.perform(patch("/api/v1/employees/EMP-1")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.firstName").value("New"));
    }

    @Test
    void deleteEmployee_returns204() throws Exception {
        doNothing().when(employeeService).deactivateEmployee("EMP-1");
        mockMvc.perform(delete("/api/v1/employees/EMP-1"))
                .andExpect(status().isNoContent());
    }

    @Test
    void getAllEmployees_returns200() throws Exception {
        when(employeeService.getAllEmployees(any(Pageable.class))).thenReturn(new PageImpl<>(List.of()));
        mockMvc.perform(get("/api/v1/employees"))
                .andExpect(status().isOk());
    }
}
