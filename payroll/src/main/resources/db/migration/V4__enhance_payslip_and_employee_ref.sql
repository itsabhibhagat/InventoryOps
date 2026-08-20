-- Enhance employee_ref table with designation, location, and statutory details
ALTER TABLE employee_ref ADD COLUMN designation VARCHAR(50);
ALTER TABLE employee_ref ADD COLUMN work_location VARCHAR(50);
ALTER TABLE employee_ref ADD COLUMN pan_number VARCHAR(20);
ALTER TABLE employee_ref ADD COLUMN pf_number VARCHAR(50);
ALTER TABLE employee_ref ADD COLUMN pf_uan VARCHAR(50);

-- Enhance payslip table with employee snapshot, work days, and net pay in words
ALTER TABLE payslip ADD COLUMN employee_name VARCHAR(200);
ALTER TABLE payslip ADD COLUMN designation VARCHAR(50);
ALTER TABLE payslip ADD COLUMN department VARCHAR(50);
ALTER TABLE payslip ADD COLUMN work_location VARCHAR(50);
ALTER TABLE payslip ADD COLUMN joining_date DATE;
ALTER TABLE payslip ADD COLUMN bank_name VARCHAR(100);
ALTER TABLE payslip ADD COLUMN bank_account_number VARCHAR(50);
ALTER TABLE payslip ADD COLUMN pan_number VARCHAR(20);
ALTER TABLE payslip ADD COLUMN pf_number VARCHAR(50);
ALTER TABLE payslip ADD COLUMN pf_uan VARCHAR(50);
ALTER TABLE payslip ADD COLUMN total_working_days INTEGER;
ALTER TABLE payslip ADD COLUMN effective_work_days INTEGER;
ALTER TABLE payslip ADD COLUMN lop_days INTEGER;
ALTER TABLE payslip ADD COLUMN master_gross_earnings DECIMAL(12, 2);
ALTER TABLE payslip ADD COLUMN net_pay_in_words VARCHAR(255);

-- Enhance payslip_line_item table with master_amount
ALTER TABLE payslip_line_item ADD COLUMN master_amount DECIMAL(12, 2);
