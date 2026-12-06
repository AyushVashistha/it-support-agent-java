package com.acme.itsupport.rag;

public interface Retriever {

    RetrievalResult retrieve(String query);
}
