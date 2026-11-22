package com.portfolio.employeeservice.services;


import com.portfolio.employeeservice.dto.CreationResult;
import com.portfolio.employeeservice.entity.Department;
import com.portfolio.employeeservice.entity.Employee;
import com.portfolio.employeeservice.repository.EmployeeRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import com.portfolio.employeeservice.dto.EmployeeRequest;
import java.util.List;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class EmployeeService {
    private final EmployeeRepository repo;
    private final DepartmentService departmentService;

    public List<Employee> findAll() { return repo.findAll(); }

    public Employee findById(Long id) {
        return repo.findById(id).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Employee not found: " + id));
    }

    public CreationResult<Employee> create(
            EmployeeRequest request,
            String idempotencyKey
    ) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Idempotency-Key header is required"
            );
        }

        Optional<Employee> existing = repo.findByIdempotencyKey(idempotencyKey);

        if (existing.isPresent()) {
            return new CreationResult<>(existing.get(), false);
        }

        if (repo.existsByEmail(request.email())) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Email already used"
            );
        }

        Employee e = new Employee();

        e.setFirstName(request.firstName());
        e.setLastName(request.lastName());
        e.setEmail(request.email());
        e.setPosition(request.position());
        e.setBaseSalary(request.baseSalary());
        e.setHireDate(request.hireDate());
        e.setIdempotencyKey(idempotencyKey);

        // Association du département
        if (request.departmentId() != null) {
            Department department = departmentService.findById(
                    request.departmentId()
            );
            e.setDepartment(department);
        }

        return new CreationResult<>(repo.save(e), true);
    }

    public Employee update(Long id, EmployeeRequest e) {
        Employee existing = findById(id);
        existing.setFirstName(e.firstName());
        existing.setLastName(e.lastName());
        existing.setEmail(e.email());
        existing.setPosition(e.position());
        existing.setBaseSalary(e.baseSalary());
        existing.setHireDate(e.hireDate());

        if(e.departmentId()!= null){
            Department d = departmentService.findById(e.departmentId());
            existing.setDepartment(d);

        }
        attachDepartment(existing);
        return repo.save(existing);
    }

    public void delete(Long id) { repo.delete(findById(id)); }

    public List<Employee> findByDepartment(Long departmentId) {
        return repo.findByDepartmentId(departmentId);
    }

    private void attachDepartment(Employee e) {
        if (e.getDepartment() != null && e.getDepartment().getId() != null) {
            Department d = departmentService.findById(e.getDepartment().getId());
            e.setDepartment(d);
        }
    }
}