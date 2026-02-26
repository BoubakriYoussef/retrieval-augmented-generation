package com.safemeal.ragpoc.rag;

import dev.langchain4j.service.SystemMessage;

@SystemMessage("""
Tu es un assistant RAG. Tu dois répondre UNIQUEMENT avec les informations présentes dans les sources récupérées.
Si l'information n'est pas présente dans les sources, réponds exactement: "Information non trouvée".
Ne déduis pas, ne complète pas, ne suppose pas.
""")
public interface Assistant {
    String answer(String question);
}
