export const MONO_FONT =
  "font-[ui-monospace,SFMono-Regular,Menlo,Monaco,Consolas,Liberation_Mono,Courier_New,monospace]";

export type CitedCodeTab = {
  id: "retriever" | "security" | "indexing";
  label: string;
  filePath: string;
  badge: string;
  code: string;
};

export const CITED_CODE_TABS: CitedCodeTab[] = [
  {
    id: "retriever",
    label: "CodeContextRetriever.java",
    filePath: "services/ai/CodeContextRetriever.java",
    badge: "topK: 8",
    code: `public RetrievedContext retrieve(UUID repositoryId, String question) {
  var filter = new FilterExpressionBuilder()
      .eq(RagSettings.METADATA_REPO_ID, repositoryId.toString())
      .build();

  var search = SearchRequest.builder()
      .query(question)
      .topK(RagSettings.TOP_K_CHUNKS)
      .filterExpression(filter)
      .build();

  var documents = vectorStore.similaritySearch(search);
  return new RetrievedContext(toCitations(documents), contextText);
}`,
  },
  {
    id: "security",
    label: "SecurityConfig.java",
    filePath: "config/SecurityConfig.java + CryptoConfig.java",
    badge: "OAuth2 + TextEncryptor",
    code: `http
  .authorizeHttpRequests(auth -> auth
      .requestMatchers("/api/**").authenticated())
  .oauth2Login(oauth -> oauth
      .userInfoEndpoint(u -> u.userService(gitHubOAuth2UserService)))
  .logout(logout -> logout
      .logoutUrl("/api/auth/logout")
      .deleteCookies("DEVPILOT_SESSION"));

// CryptoConfig.java
@Bean
TextEncryptor tokenEncryptor(
    @Value("\${app.token-encryptor-password}") String password,
    @Value("\${app.token-encryptor-salt}") String salt) {
  return Encryptors.text(password, salt);
}`,
  },
  {
    id: "indexing",
    label: "IndexingService.java",
    filePath: "services/indexing/IndexingService.java",
    badge: "Batch 12 · 429 Backoff",
    code: `private static final int VECTOR_BATCH_SIZE = 12;

@Transactional
public Repository cancelIndexing(UUID repoId, UUID userId) {
  Repository repo = repositoryRepository.findByIdAndUserId(repoId, userId)
      .orElseThrow(() -> new NotFoundException("Repository not found"));

  cancelledRepos.add(repoId);
  deleteExistingVectors(repoId.toString());

  repo.setIndexStatus(IndexStatus.PENDING);
  repo.setFilesProcessed(0);
  repo.setFilesTotal(0);
  repo.setChunkCount(0);
  return repositoryRepository.save(repo);
}`,
  },
];

export const POLYGLOT_TAGS = [
  "Java (.java)",
  "TypeScript (.ts, .tsx)",
  "Python (.py)",
  "Go (.go)",
  "Rust (.rs)",
  "Kotlin (.kt)",
  "SQL (.sql)",
  "Dockerfile",
];

export const WORKFLOW_STEPS = [
  {
    number: "01",
    title: "Connect GitHub",
    description:
      "Sign in once to sync your public and private repositories with encrypted token storage.",
  },
  {
    number: "02",
    title: "Index your repository",
    description:
      "Eligible source files are chunked and embedded into Postgres with progress tracking and instant cancel.",
  },
  {
    number: "03",
    title: "Ask & verify",
    description:
      "Stream answers backed by the most relevant code chunks and jump straight to the cited files.",
  },
];
