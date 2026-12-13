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
package dev.jcputney.elearning.parser.parsers;

import dev.jcputney.elearning.parser.exception.ManifestParseException;
import dev.jcputney.elearning.parser.input.common.serialization.NormalizedIdDeserializer;
import dev.jcputney.elearning.parser.input.scorm2004.ADLSeq;
import dev.jcputney.elearning.parser.input.scorm2004.IMSSS;
import dev.jcputney.elearning.parser.input.scorm2004.Scorm2004Manifest;
import dev.jcputney.elearning.parser.input.scorm2004.adl.sequencing.ADLObjective;
import dev.jcputney.elearning.parser.input.scorm2004.adl.sequencing.ADLObjectives;
import dev.jcputney.elearning.parser.input.scorm2004.adl.sequencing.MapInfo;
import dev.jcputney.elearning.parser.input.scorm2004.ims.cp.Scorm2004Item;
import dev.jcputney.elearning.parser.input.scorm2004.ims.cp.Scorm2004Organization;
import dev.jcputney.elearning.parser.input.scorm2004.ims.ss.objective.Scorm2004Objective;
import dev.jcputney.elearning.parser.input.scorm2004.ims.ss.objective.Scorm2004ObjectiveMapping;
import dev.jcputney.elearning.parser.input.scorm2004.ims.ss.objective.Scorm2004Objectives;
import dev.jcputney.elearning.parser.input.scorm2004.ims.ss.sequencing.Sequencing;
import dev.jcputney.elearning.parser.util.XmlParsingUtils;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.stream.XMLStreamException;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.xml.sax.SAXException;

/** Binds a SCORM 2004 manifest and preserves both namespaces of sequencing objectives. */
final class Scorm2004ManifestBinding {

  private Scorm2004ManifestBinding() {
  }

  static Scorm2004Manifest bind(byte[] bytes, String path)
      throws IOException, XMLStreamException, ManifestParseException {
    Scorm2004Manifest manifest = XmlParsingUtils.parseXmlToObject(
        new ByteArrayInputStream(bytes), Scorm2004Manifest.class, path);
    restoreSequencingObjectives(manifest, bytes);
    return manifest;
  }

  /**
   * Restores namespace-distinct IMS and ADL objective containers after Jackson's XML binding has
   * collapsed same-local-name {@code objectives} elements.
   */
  private static void restoreSequencingObjectives(Scorm2004Manifest manifest, byte[] bytes)
      throws ManifestParseException {
    if (manifest == null || bytes == null || bytes.length == 0) {
      return;
    }

    try {
      Document document = parseNamespaceAwareDocument(bytes);
      Element root = document.getDocumentElement();
      restoreOrganizationSequencingObjectives(manifest, root);
      restoreSequencingCollectionObjectives(manifest, root);
    } catch (IOException | ParserConfigurationException | SAXException e) {
      throw new ManifestParseException(
          "Failed to restore SCORM 2004 sequencing objectives: " + e.getMessage(), e);
    }
  }

  private static Document parseNamespaceAwareDocument(byte[] bytes)
      throws ParserConfigurationException, IOException, SAXException {
    DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
    factory.setNamespaceAware(true);
    factory.setXIncludeAware(false);
    factory.setExpandEntityReferences(false);
    factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
    factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
    factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
    factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
    try {
      factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
      factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
    } catch (IllegalArgumentException ignored) {
      // Some parsers do not support JAXP access attributes.
    }
    return factory
        .newDocumentBuilder()
        .parse(new ByteArrayInputStream(bytes));
  }

  private static void restoreOrganizationSequencingObjectives(Scorm2004Manifest manifest,
      Element root) {
    if (manifest.getOrganizations() == null || manifest
        .getOrganizations()
        .getOrganizationList() == null) {
      return;
    }

    Element organizationsElement = firstDirectChild(root, Scorm2004Manifest.NAMESPACE_URI,
        "organizations");
    if (organizationsElement == null) {
      return;
    }

    List<Element> organizationElements = directChildren(organizationsElement,
        Scorm2004Manifest.NAMESPACE_URI, "organization");
    int organizationIndex = 0;
    for (Element organizationElement : organizationElements) {
      Scorm2004Organization organization = findOrganization(manifest
          .getOrganizations()
          .getOrganizationList(), organizationElement, organizationIndex);
      organizationIndex++;
      if (organization == null) {
        continue;
      }

      restoreSequencingObjectives(firstDirectChild(organizationElement, IMSSS.NAMESPACE_URI,
          "sequencing"), organization.getSequencing());
      restoreItemSequencingObjectives(organization.getItems(), organizationElement);
    }
  }

  private static Scorm2004Organization findOrganization(List<Scorm2004Organization> organizations,
      Element organizationElement, int fallbackIndex) {
    String identifier = optionalAttribute(organizationElement, "identifier");
    if (identifier != null) {
      for (Scorm2004Organization organization : organizations) {
        if (organization != null && identifier.equals(organization.getIdentifier())) {
          return organization;
        }
      }
    }
    return fallbackIndex < organizations.size() ? organizations.get(fallbackIndex) : null;
  }

  private static void restoreItemSequencingObjectives(List<Scorm2004Item> items,
      Element parentElement) {
    if (items == null || items.isEmpty()) {
      return;
    }

    List<Element> itemElements = directChildren(parentElement, Scorm2004Manifest.NAMESPACE_URI,
        "item");
    int itemIndex = 0;
    for (Element itemElement : itemElements) {
      Scorm2004Item item = findItem(items, itemElement, itemIndex);
      itemIndex++;
      if (item == null) {
        continue;
      }

      restoreSequencingObjectives(firstDirectChild(itemElement, IMSSS.NAMESPACE_URI, "sequencing"),
          item.getSequencing());
      restoreItemSequencingObjectives(item.getItems(), itemElement);
    }
  }

  private static Scorm2004Item findItem(List<Scorm2004Item> items, Element itemElement,
      int fallbackIndex) {
    String identifier = optionalAttribute(itemElement, "identifier");
    if (identifier != null) {
      for (Scorm2004Item item : items) {
        if (item != null && identifier.equals(item.getIdentifier())) {
          return item;
        }
      }
    }
    return fallbackIndex < items.size() ? items.get(fallbackIndex) : null;
  }

  private static void restoreSequencingCollectionObjectives(Scorm2004Manifest manifest,
      Element root) {
    if (manifest.getSequencingCollection() == null || manifest
        .getSequencingCollection()
        .getSequencingList() == null) {
      return;
    }

    Element collectionElement = firstDirectChild(root, IMSSS.NAMESPACE_URI,
        "sequencingCollection");
    if (collectionElement == null) {
      return;
    }

    List<Element> sequencingElements = directChildren(collectionElement, IMSSS.NAMESPACE_URI,
        "sequencing");
    List<Sequencing> sequencingList = manifest
        .getSequencingCollection()
        .getSequencingList();
    int sequencingIndex = 0;
    for (Element sequencingElement : sequencingElements) {
      Sequencing sequencing = findSequencing(sequencingList, sequencingElement, sequencingIndex);
      sequencingIndex++;
      restoreSequencingObjectives(sequencingElement, sequencing);
    }
  }

  private static Sequencing findSequencing(List<Sequencing> sequencingList,
      Element sequencingElement, int fallbackIndex) {
    String id = optionalAttribute(sequencingElement, "ID");
    if (id != null) {
      for (Sequencing sequencing : sequencingList) {
        if (sequencing != null && id.equals(sequencing.getId())) {
          return sequencing;
        }
      }
    }
    return fallbackIndex < sequencingList.size() ? sequencingList.get(fallbackIndex) : null;
  }

  private static void restoreSequencingObjectives(Element sequencingElement,
      Sequencing sequencing) {
    if (sequencingElement == null || sequencing == null) {
      return;
    }

    Element imsObjectivesElement = firstDirectChild(sequencingElement, IMSSS.NAMESPACE_URI,
        "objectives");
    Element adlObjectivesElement = firstDirectChild(sequencingElement, ADLSeq.NAMESPACE_URI,
        "objectives");
    if (imsObjectivesElement != null || adlObjectivesElement != null) {
      sequencing.setObjectives(parseImsObjectives(imsObjectivesElement));
      sequencing.setAdlObjectives(parseAdlObjectives(adlObjectivesElement));
    }
  }

  private static Scorm2004Objectives parseImsObjectives(Element objectivesElement) {
    if (objectivesElement == null) {
      return null;
    }

    Scorm2004Objectives objectives = new Scorm2004Objectives();
    objectives.setPrimaryObjective(parseImsObjective(firstDirectChild(objectivesElement,
        IMSSS.NAMESPACE_URI, "primaryObjective")));

    List<Scorm2004Objective> objectiveList = directChildren(objectivesElement,
        IMSSS.NAMESPACE_URI, "objective")
        .stream()
        .map(Scorm2004ManifestBinding::parseImsObjective)
        .toList();
    if (!objectiveList.isEmpty()) {
      objectives.setObjectiveList(objectiveList);
    }
    return objectives;
  }

  private static Scorm2004Objective parseImsObjective(Element objectiveElement) {
    if (objectiveElement == null) {
      return null;
    }

    Scorm2004Objective objective = new Scorm2004Objective();
    objective.setObjectiveID(optionalAttribute(objectiveElement, "objectiveID"));
    setBooleanAttribute(objectiveElement, "satisfiedByMeasure",
        objective::setSatisfiedByMeasure);

    Element minNormalizedMeasure = firstDirectChild(objectiveElement, IMSSS.NAMESPACE_URI,
        "minNormalizedMeasure");
    if (minNormalizedMeasure != null) {
      String value = minNormalizedMeasure
          .getTextContent()
          .trim();
      if (!value.isEmpty()) {
        try {
          objective.setMinNormalizedMeasure(Double.valueOf(value));
        } catch (NumberFormatException ignored) {
          // Minimum normalized measure remains null as default.
        }
      }
    }

    List<Scorm2004ObjectiveMapping> mapInfo = directChildren(objectiveElement,
        IMSSS.NAMESPACE_URI, "mapInfo")
        .stream()
        .map(Scorm2004ManifestBinding::parseImsMapInfo)
        .toList();
    if (!mapInfo.isEmpty()) {
      objective.setMapInfo(mapInfo);
    }
    return objective;
  }

  private static Scorm2004ObjectiveMapping parseImsMapInfo(Element mapInfoElement) {
    Scorm2004ObjectiveMapping mapping = new Scorm2004ObjectiveMapping();
    mapping.setTargetObjectiveID(normalizeTargetObjectiveId(
        optionalAttribute(mapInfoElement, "targetObjectiveID")));
    setBooleanAttribute(mapInfoElement, "readSatisfiedStatus", mapping::setReadSatisfiedStatus);
    setBooleanAttribute(mapInfoElement, "readNormalizedMeasure",
        mapping::setReadNormalizedMeasure);
    setBooleanAttribute(mapInfoElement, "writeSatisfiedStatus",
        mapping::setWriteSatisfiedStatus);
    setBooleanAttribute(mapInfoElement, "writeNormalizedMeasure",
        mapping::setWriteNormalizedMeasure);
    setBooleanAttribute(mapInfoElement, "readCompletionStatus",
        mapping::setReadCompletionStatus);
    setBooleanAttribute(mapInfoElement, "writeCompletionStatus",
        mapping::setWriteCompletionStatus);
    return mapping;
  }

  private static ADLObjectives parseAdlObjectives(Element objectivesElement) {
    if (objectivesElement == null) {
      return null;
    }

    List<ADLObjective> objectiveList = directChildren(objectivesElement, ADLSeq.NAMESPACE_URI,
        "objective")
        .stream()
        .map(Scorm2004ManifestBinding::parseAdlObjective)
        .toList();
    ADLObjectives objectives = new ADLObjectives();
    if (!objectiveList.isEmpty()) {
      objectives.setObjectiveList(objectiveList);
    }
    return objectives;
  }

  private static ADLObjective parseAdlObjective(Element objectiveElement) {
    ADLObjective objective = new ADLObjective();
    objective.setObjectiveID(optionalAttribute(objectiveElement, "objectiveID"));
    List<MapInfo> mapInfoList = directChildren(objectiveElement, ADLSeq.NAMESPACE_URI, "mapInfo")
        .stream()
        .map(Scorm2004ManifestBinding::parseAdlMapInfo)
        .toList();
    if (!mapInfoList.isEmpty()) {
      objective.setMapInfoList(mapInfoList);
    }
    return objective;
  }

  private static MapInfo parseAdlMapInfo(Element mapInfoElement) {
    MapInfo mapInfo = new MapInfo();
    mapInfo.setTargetObjectiveID(normalizeTargetObjectiveId(
        optionalAttribute(mapInfoElement, "targetObjectiveID")));
    setBooleanAttribute(mapInfoElement, "readRawScore", mapInfo::setReadRawScore);
    setBooleanAttribute(mapInfoElement, "readMinScore", mapInfo::setReadMinScore);
    setBooleanAttribute(mapInfoElement, "readMaxScore", mapInfo::setReadMaxScore);
    setBooleanAttribute(mapInfoElement, "readCompletionStatus",
        mapInfo::setReadCompletionStatus);
    setBooleanAttribute(mapInfoElement, "readProgressMeasure",
        mapInfo::setReadProgressMeasure);
    setBooleanAttribute(mapInfoElement, "writeRawScore", mapInfo::setWriteRawScore);
    setBooleanAttribute(mapInfoElement, "writeMinScore", mapInfo::setWriteMinScore);
    setBooleanAttribute(mapInfoElement, "writeMaxScore", mapInfo::setWriteMaxScore);
    setBooleanAttribute(mapInfoElement, "writeCompletionStatus",
        mapInfo::setWriteCompletionStatus);
    setBooleanAttribute(mapInfoElement, "writeProgressMeasure",
        mapInfo::setWriteProgressMeasure);
    return mapInfo;
  }

  private static String normalizeTargetObjectiveId(String value) {
    if (value == null) {
      return null;
    }
    String decodedWhitespace = value.replaceAll("(?i)%(?:20|09|0A|0D)", " ");
    return NormalizedIdDeserializer.normalize(decodedWhitespace);
  }

  private static void setBooleanAttribute(Element element, String attributeName,
      Consumer<Boolean> setter) {
    String value = optionalAttribute(element, attributeName);
    if (value != null) {
      setter.accept(Boolean.parseBoolean(value));
    }
  }

  private static String optionalAttribute(Element element, String attributeName) {
    if (element == null || !element.hasAttribute(attributeName)) {
      return null;
    }
    String value = element
        .getAttribute(attributeName)
        .trim();
    return value.isEmpty() ? null : value;
  }

  private static Element firstDirectChild(Element parent, String namespaceUri, String localName) {
    List<Element> children = directChildren(parent, namespaceUri, localName);
    return children.isEmpty() ? null : children.get(0);
  }

  private static List<Element> directChildren(Element parent,
      String namespaceUri, String localName) {
    if (parent == null) {
      return List.of();
    }

    List<Element> children = new ArrayList<>();
    Node child = parent.getFirstChild();
    while (child != null) {
      if (child instanceof Element element
          && namespaceUri.equals(element.getNamespaceURI())
          && localName.equals(element.getLocalName())) {
        children.add(element);
      }
      child = child.getNextSibling();
    }
    return children;
  }
}
