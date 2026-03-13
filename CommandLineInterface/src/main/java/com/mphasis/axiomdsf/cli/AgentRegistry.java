package com.mphasis.axiomdsf.cli;

import java.util.*;

/**
 * Defines the 10-agent SDLC pipeline with input/output file mappings.
 * Agent sequence, names, and file conventions match the .agent.md definitions
 * and the existing workspace file structure.
 */
public class AgentRegistry {

    public static class AgentDef {
        private final int sequence;
        private final String name;
        private final String inputFileName;
        private final String outputFileName;
        private final List<String> extraOutputFiles;
        private final List<Integer> inputSourceAgents;

        public AgentDef(int sequence, String name, String inputFileName, String outputFileName,
                        List<String> extraOutputFiles, List<Integer> inputSourceAgents) {
            this.sequence = sequence;
            this.name = name;
            this.inputFileName = inputFileName;
            this.outputFileName = outputFileName;
            this.extraOutputFiles = extraOutputFiles;
            this.inputSourceAgents = inputSourceAgents;
        }

        public int getSequence() { return sequence; }
        public String getName() { return name; }
        public String getInputFileName() { return inputFileName; }
        public String getOutputFileName() { return outputFileName; }
        public List<String> getExtraOutputFiles() { return extraOutputFiles; }
        public List<Integer> getInputSourceAgents() { return inputSourceAgents; }
    }

    private static final List<AgentDef> PIPELINE = List.of(
        new AgentDef(1, "RequirementAnalysisRefinementAgent",
            "input_raw_requirement.md", "output_refined_requirement.md",
            List.of(), List.of()),
        new AgentDef(2, "HLSAgent",
            "input_refined_requirement.md", "output_high_level_solution.md",
            List.of(), List.of(1)),
        new AgentDef(3, "HLDAgent",
            "input_hls_solution.md", "output_high_level_design.md",
            List.of(), List.of(2)),
        new AgentDef(4, "UserStoryAgent",
            "input_hld_blueprint.md", "output_user_stories.md",
            List.of(), List.of(3)),
        new AgentDef(5, "TDDAgent",
            "input_user_stories.md", "output_tdd_test_strategy.md",
            List.of(), List.of(4)),
        new AgentDef(6, "LLDAgent",
            "input_tdd_and_hld.md", "output_low_level_design.md",
            List.of(), List.of(5, 3)),
        new AgentDef(7, "CodingAgent",
            "input_lld_and_tdd.md", "output_implemented_code.md",
            List.of(), List.of(6, 5)),
        new AgentDef(8, "BDDAgent",
            "input_user_stories_and_code.md", "output_bdd_scenarios.md",
            List.of(), List.of(4, 7)),
        new AgentDef(9, "SecurityAgent",
            "input_security_code.md", "output_security_analysis.md",
            List.of("security-report.json"), List.of(7)),
        new AgentDef(10, "StaticCodeAnalysisAgent",
            "input_source_code.md", "output_static_analysis.md",
            List.of(), List.of(7))
    );

    public static List<AgentDef> getPipeline() {
        return PIPELINE;
    }

    public static AgentDef getBySequence(int seq) {
        return PIPELINE.stream()
            .filter(a -> a.getSequence() == seq)
            .findFirst()
            .orElse(null);
    }

    public static AgentDef getByName(String name) {
        return PIPELINE.stream()
            .filter(a -> a.getName().equalsIgnoreCase(name))
            .findFirst()
            .orElse(null);
    }

    public static int getTotalAgents() {
        return PIPELINE.size();
    }
}
