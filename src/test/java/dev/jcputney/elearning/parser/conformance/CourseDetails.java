/*
 * Copyright (c) 2026 Jonathan Putney
 * SPDX-License-Identifier: Apache-2.0
 */
package dev.jcputney.elearning.parser.conformance;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import dev.jcputney.elearning.parser.input.scorm12.ims.cp.Scorm12Item;
import dev.jcputney.elearning.parser.input.scorm2004.ims.cp.Scorm2004Item;
import dev.jcputney.elearning.parser.output.ModuleMetadata;
import dev.jcputney.elearning.parser.output.metadata.scorm12.Scorm12Metadata;
import dev.jcputney.elearning.parser.output.metadata.scorm2004.Scorm2004Metadata;
import dev.jcputney.elearning.parser.output.metadata.xapi.XapiMetadata;
import java.util.List;

/** Protocol 3 projects explicit declarations, leaving absent detail maps out of the response. */
final class CourseDetails {

  private static final ObjectMapper JSON = new ObjectMapper();

  private CourseDetails() {
  }

  static void addTo(ObjectNode out, ModuleMetadata<?> metadata) {
    if (metadata instanceof Scorm12Metadata scorm) {
      var org = scorm.getManifest().getOrganizations().getDefault();
      if (org != null) {
        actions(out, org.getItems());
      }
    } else if (metadata instanceof Scorm2004Metadata scorm) {
      var org = scorm.getManifest().getOrganizations().getDefault();
      if (org != null) {
        sequencing(out, org.getItems());
      }
    } else if (metadata instanceof XapiMetadata xapi) {
      var activity = xapi.getActivities().get(0);
      if (activity.getLaunches() != null && activity.getLaunches().size() > 1) {
        out.putPOJO("localizedLaunches", xapi.getLocalizedLaunches());
      }
      if (!activity.getExtensions().isEmpty()) {
        out.putPOJO("extensions", activity.getExtensions());
      }
    }
  }

  private static void actions(ObjectNode out, List<Scorm12Item> items) {
    if (items == null) {
      return;
    }
    for (var item : items) {
      if (item.getTimeLimitAction() != null) {
        out.withObjectProperty("timeLimitActions")
            .set(item.getIdentifier(), JSON.valueToTree(item.getTimeLimitAction()));
      }
      actions(out, item.getItems());
    }
  }

  private static void sequencing(ObjectNode out, List<Scorm2004Item> items) {
    if (items == null) {
      return;
    }
    for (var item : items) {
      String id = item.getIdentifier();
      var presentation = item.getPresentation();
      if (presentation != null && presentation.getNavigationInterface() != null) {
        var hidden = presentation.getNavigationInterface().getHideLMSUI();
        if (hidden != null && !hidden.isEmpty()) {
          out.withObjectProperty("hiddenNavigation").putPOJO(id, hidden);
        }
      }
      var seq = item.getSequencing();
      if (seq != null && seq.getObjectives() != null) {
        var primary = seq.getObjectives().getPrimaryObjective();
        if (primary != null && primary.getObjectiveID() != null) {
          out.withObjectProperty("primaryObjectives").put(id, primary.getObjectiveID());
        }
      }
      if (seq != null && seq.getRollupRules() != null) {
        var rules = seq.getRollupRules().getRollupRuleList();
        if (rules != null) {
          for (var rule : rules) {
            var action = rule.getRollupAction();
            if (action != null && action.getAction() != null) {
              out.withObjectProperty("rollupActions").withArrayProperty(id)
                  .addPOJO(action.getAction());
            }
          }
        }
      }
      sequencing(out, item.getItems());
    }
  }
}
