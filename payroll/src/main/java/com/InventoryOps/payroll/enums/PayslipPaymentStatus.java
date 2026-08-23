package com.InventoryOps.payroll.enums;

/**
 * Where an individual payslip stands in the disbursement flow (Section 14: Payroll consumes
 * PaymentCompleted/PaymentFailed and marks the payslip PAID or FAILED).
 *
 * <p>Deliberately separate from {@link PayrollStatus}: a payroll period can be fully PROCESSED
 * while three individual employees remain unpaid because their bank details were stale. Collapsing
 * the two would hide exactly the cases Finance needs to see.
 */
public enum PayslipPaymentStatus {

    /** Calculated but not yet sent for payment. */
    NOT_STARTED,

    /** Handed to Payment Service; the bank has it. */
    INITIATED,

    /** Settled into the employee's account. */
    PAID,

    /** The bank rejected it — bad account, closed account, insufficient balance at source. */
    FAILED,

    /** Settled, then returned by the receiving bank. Needs to be paid again. */
    REVERSED
}
