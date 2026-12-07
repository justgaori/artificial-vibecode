package com.promptbench.domain;

/** 생성 직후 PENDING_VALIDATION → 참조 해답이 모든 테스트를 통과하면 VALIDATED(출제 가능), 아니면 REJECTED. */
public enum ProblemStatus { PENDING_VALIDATION, VALIDATED, REJECTED }
