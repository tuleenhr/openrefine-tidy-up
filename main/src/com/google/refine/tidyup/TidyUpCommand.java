
package com.google.refine.tidyup;

import java.io.IOException;
import java.util.Map;
import java.util.Properties;

import javax.servlet.ServletException;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import com.google.refine.browsing.EngineConfig;
import com.google.refine.commands.EngineDependentCommand;
import com.google.refine.model.AbstractOperation;
import com.google.refine.model.Project;

/**
 * Starts Tidy Up on a column with the type and format the user picked.
 */
public class TidyUpCommand extends EngineDependentCommand {

    @Override
    public void doPost(HttpServletRequest request, HttpServletResponse response) throws ServletException, IOException {
        if (!hasValidCSRFToken(request)) {
            respondCSRFError(response);
            return;
        }
        try {
            // [START] Keep the engine-dependent command's validation/queue flow, adding this run's result ID to pending
            Project project = getProject(request);
            AbstractOperation operation = createOperation(project, request, getEngineConfig(request));
            operation.validate();
            TidyUpOperation.TidyUpProcess process = (TidyUpOperation.TidyUpProcess) operation.createProcess(project, new Properties());
            project.processManager.queueProcess(process);
            respondJSON(response, Map.of("code", "pending", "resultId", process.getResultID()));
            // [END]
        } catch (Exception e) {
            respondException(response, e);
        }
    }

    @Override
    protected AbstractOperation createOperation(Project project,
            HttpServletRequest request, EngineConfig engineConfig) throws Exception {

        return new TidyUpOperation(
                engineConfig,
                request.getParameter("columnName"),
                request.getParameter("type"),
                request.getParameter("format"),
                TidyUpOptions.fromRequest(request));
    }
}
