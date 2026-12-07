package com.promptbench.grading;

import com.fasterxml.jackson.databind.JsonNode;

public record CaseResult(int index, boolean passed, JsonNode args, JsonNode expected, String actual, String error, Double timeMs, String referenceHtml) {}
