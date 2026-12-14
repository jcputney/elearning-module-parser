/*
 * Copyright (c) 2024-2026 Jonathan Putney
 *
 * Licensed under the Apache License, Version 2.0 (the "License").
 * You may not use this file except in compliance with the License.
 * You may obtain a copy of the License at the project root LICENSE file
 * or at http://www.apache.org/licenses/LICENSE-2.0
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package dev.jcputney.elearning.parser.input.aicc.prereq;

import static dev.jcputney.elearning.parser.input.aicc.prereq.AiccPrerequisiteNode.leaf;
import static dev.jcputney.elearning.parser.input.aicc.prereq.AiccPrerequisiteNodeType.AND;
import static dev.jcputney.elearning.parser.input.aicc.prereq.AiccPrerequisiteNodeType.NOT;
import static dev.jcputney.elearning.parser.input.aicc.prereq.AiccPrerequisiteNodeType.OR;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class AiccPrerequisiteParserTest {

  @ParameterizedTest
  @ValueSource(strings = {"A | B & !*C", "A or B AnD not *C", "A|B,~*C", "A|B;!*C"})
  void negationBindsBeforeAndThenOr(String input) {
    var expression = AiccPrerequisiteParser.parse(input).orElseThrow();

    assertFalse(expression.isMandatory());
    assertEquals(List.of("A", "B", "C"), expression.getReferencedAuIds());
    assertEquals(List.of("C"), expression.getOptionalAuIds());
    assertEquals(List.of("A", "B", "C", "NOT", "AND", "OR"), postfix(expression));

    var negation = new AiccPrerequisiteNode(NOT, "NOT", List.of(leaf("C")));
    var conjunction = new AiccPrerequisiteNode(AND, "AND", List.of(leaf("B"), negation));
    assertEquals(new AiccPrerequisiteNode(OR, "OR", List.of(leaf("A"), conjunction)),
        expression.getAst());
  }

  @Test
  void parenthesesOverridePrecedence() {
    var expression = AiccPrerequisiteParser.parse("(A | B) & !C").orElseThrow();

    assertTrue(expression.isMandatory());
    assertEquals(List.of("A", "B", "OR", "C", "NOT", "AND"), postfix(expression));
    assertEquals(AND, expression.getAst().getType());
  }

  @Test
  void referencesAreUniqueInEncounterOrderButPostfixRetainsRepeatedOperands() {
    var expression = AiccPrerequisiteParser.parse(" *B & A | *B ").orElseThrow();

    assertEquals("*B & A | *B", expression.getRawExpression());
    assertEquals(List.of("B", "A"), expression.getReferencedAuIds());
    assertEquals(List.of("B"), expression.getOptionalAuIds());
    assertEquals(List.of("B", "A", "AND", "B", "OR"), postfix(expression));
  }

  @ParameterizedTest
  @ValueSource(strings = {"A AND", "NOT", "A B", "()", "*"})
  void retainsMalformedExpressionWithoutInventingATree(String input) {
    var expression = AiccPrerequisiteParser.parse(input).orElseThrow();

    assertEquals(input, expression.getRawExpression());
    assertNull(expression.getAst());
  }

  @ParameterizedTest
  @NullAndEmptySource
  @ValueSource(strings = {" \t "})
  void blankInputHasNoExpression(String input) {
    assertTrue(AiccPrerequisiteParser.parse(input).isEmpty());
  }

  private static List<String> postfix(AiccPrerequisiteExpression expression) {
    return expression.getPostfixTokens().stream().map(AiccPrerequisiteToken::getValue).toList();
  }
}
