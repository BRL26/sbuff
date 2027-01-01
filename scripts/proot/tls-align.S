/* 64-byte aligned TLS section so the ELF PT_TLS segment meets Android arm64 requirements. */
    .section .tdata,"awT",%progbits
    .balign 64
    .globl sbuff_tls_anchor
    .type sbuff_tls_anchor, %tls_object
    .size sbuff_tls_anchor, 64
sbuff_tls_anchor:
    .space 64
