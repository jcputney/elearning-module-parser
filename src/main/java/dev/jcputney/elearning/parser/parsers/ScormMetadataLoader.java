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

import dev.jcputney.elearning.parser.api.LoadableMetadata;
import dev.jcputney.elearning.parser.api.ModuleFileProvider;
import dev.jcputney.elearning.parser.config.FileExistenceValidator;
import dev.jcputney.elearning.parser.input.scorm12.Scorm12Manifest;
import dev.jcputney.elearning.parser.input.scorm12.ims.cp.Scorm12File;
import dev.jcputney.elearning.parser.input.scorm12.ims.cp.Scorm12Item;
import dev.jcputney.elearning.parser.input.scorm12.ims.cp.Scorm12Organization;
import dev.jcputney.elearning.parser.input.scorm12.ims.cp.Scorm12Resource;
import dev.jcputney.elearning.parser.input.scorm2004.Scorm2004Manifest;
import dev.jcputney.elearning.parser.input.scorm2004.ims.cp.Scorm2004File;
import dev.jcputney.elearning.parser.input.scorm2004.ims.cp.Scorm2004Item;
import dev.jcputney.elearning.parser.input.scorm2004.ims.cp.Scorm2004Organization;
import dev.jcputney.elearning.parser.input.scorm2004.ims.cp.Scorm2004Resource;
import dev.jcputney.elearning.parser.util.XmlParsingUtils;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.stream.Collectors;
import javax.xml.stream.XMLStreamException;

/** Loads external metadata in manifest, resource, then organization order for both editions. */
final class ScormMetadataLoader {

  private final ModuleFileProvider provider;

  ScormMetadataLoader(ModuleFileProvider provider) {
    this.provider = provider;
  }

  void load(Scorm12Manifest manifest) throws IOException, XMLStreamException {
    loadMetadata(manifest.getMetadata());
    loadResources(manifest.getResources().getResourceList(),
        Scorm12Resource::getMetadata, Scorm12Resource::getFiles,
        Scorm12File::getMetadata, Scorm12File::getHref, Scorm12File::setExists);
    loadOrganizations(manifest.getOrganizations().getOrganizationList(),
        Scorm12Organization::getMetadata, Scorm12Organization::getItems,
        Scorm12Item::getMetadata, Scorm12Item::getItems);
  }

  void load(Scorm2004Manifest manifest) throws IOException, XMLStreamException {
    loadMetadata(manifest.getMetadata());
    loadResources(manifest.getResources().getResourceList(),
        Scorm2004Resource::getMetadata, Scorm2004Resource::getFiles,
        Scorm2004File::getMetadata, Scorm2004File::getHref, Scorm2004File::setExists);
    loadOrganizations(manifest.getOrganizations().getOrganizationList(),
        Scorm2004Organization::getMetadata, Scorm2004Organization::getItems,
        Scorm2004Item::getMetadata, Scorm2004Item::getItems);
  }

  void loadMetadata(LoadableMetadata metadata) throws IOException, XMLStreamException {
    if (metadata != null) {
      XmlParsingUtils.loadExternalMetadataIntoMetadata(metadata, provider);
    }
  }

  private <R, F> void loadResources(List<R> resources,
      Function<R, LoadableMetadata> resourceMetadata, Function<R, List<F>> resourceFiles,
      Function<F, LoadableMetadata> fileMetadata, Function<F, String> href,
      BiConsumer<F, Boolean> setExists) throws IOException, XMLStreamException {
    if (resources == null) {
      return;
    }
    for (R resource : resources) {
      loadMetadata(resourceMetadata.apply(resource));
      List<F> files = resourceFiles.apply(resource);
      if (files == null || files.isEmpty()) {
        continue;
      }
      if (FileExistenceValidator.isEnabled()) {
        checkFiles(files, href, setExists);
      }
      for (F file : files) {
        loadMetadata(fileMetadata.apply(file));
      }
    }
  }

  private <F> void checkFiles(List<F> files, Function<F, String> href,
      BiConsumer<F, Boolean> setExists) {
    // Preserve the mutable batch that both editions supplied to custom providers.
    List<String> paths = files.stream()
        .map(href)
        .filter(Objects::nonNull)
        .collect(Collectors.toCollection(ArrayList::new));
    Map<String, Boolean> results = paths.isEmpty()
        ? Map.of() : provider.fileExistsBatch(paths);
    for (F file : files) {
      String path = href.apply(file);
      setExists.accept(file, path != null && Boolean.TRUE.equals(results.get(path)));
    }
  }

  private <O, I> void loadOrganizations(List<O> organizations,
      Function<O, LoadableMetadata> orgMetadata, Function<O, List<I>> orgItems,
      Function<I, LoadableMetadata> itemMetadata, Function<I, List<I>> children)
      throws IOException, XMLStreamException {
    if (organizations == null) {
      return;
    }
    for (O organization : organizations) {
      loadMetadata(orgMetadata.apply(organization));
      loadItems(orgItems.apply(organization), itemMetadata, children);
    }
  }

  private <I> void loadItems(List<I> items, Function<I, LoadableMetadata> metadata,
      Function<I, List<I>> children) throws IOException, XMLStreamException {
    if (items == null) {
      return;
    }
    for (I item : items) {
      loadMetadata(metadata.apply(item));
      loadItems(children.apply(item), metadata, children);
    }
  }
}
