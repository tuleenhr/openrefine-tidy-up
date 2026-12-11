
package com.google.refine.tidyup;

import java.io.IOException;
import java.util.Map;

import javax.servlet.ServletException;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import org.apache.commons.lang.Validate;

import com.google.refine.commands.Command;
import com.google.refine.model.Project;

/**
 * Reads one run's completion summary without changing cells, flags, history or the cached result.
 */
public class TidyUpResultCommand extends Command {

    @Override
    public void doGet(HttpServletRequest request, HttpServletResponse response) throws ServletException, IOException {
        try {
            Project project = getProject(request);
            String resultID = request.getParameter("resultId");
            Validate.notEmpty(resultID, "Missing result ID");
            TidyUpResults.Result result = TidyUpResults.INSTANCE.get(project.id, resultID);
            respondJSON(response, result == null ? Map.of("status", "unavailable") : result);
        } catch (Exception e) {
            respondException(response, e);
        }
    }

    @Override
    public boolean logRequests() {
        return false;
    }
}
