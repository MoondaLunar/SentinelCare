package com.sentinelcare.service;

import com.sentinelcare.entity.ConsultNote;
import com.sentinelcare.repository.ConsultNoteRepository;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class ConsultNoteService {

    private final ConsultNoteRepository consultNoteRepository;
    private final PatientAuthorizationService patientAuthorizationService;

    public ConsultNoteService(ConsultNoteRepository consultNoteRepository, PatientAuthorizationService patientAuthorizationService) {
        this.consultNoteRepository = consultNoteRepository;
        this.patientAuthorizationService = patientAuthorizationService;
    }

    public List<ConsultNote> getAllNotes() {
        if (patientAuthorizationService.isAdmin()) {
            return consultNoteRepository.findAll();
        }
        String username = patientAuthorizationService.currentUsername();
        if (username == null || username.isBlank()) {
            return List.of();
        }
        return consultNoteRepository.findByPatientAssignedClinician(username);
    }

    public ConsultNote createNote(ConsultNote consultNote) {
        if (consultNote == null || consultNote.getPatient() == null) {
            throw new IllegalArgumentException("Consult note requires a patient.");
        }
        String author = patientAuthorizationService.currentUsername();
        if (author == null || author.isBlank()
                || (!patientAuthorizationService.isAdmin() && !patientAuthorizationService.isClinician())) {
            throw new SecurityException("Authenticated clinical staff required.");
        }
        if (!patientAuthorizationService.canAccessPatient(consultNote.getPatient().getId())) {
            throw new SecurityException("Clinician cannot create notes for an unauthorized patient.");
        }
        // Persist a new note with server-derived authorship and a loaded, authorized patient.
        // Never trust providerName or entity identity supplied by the request.
        ConsultNote attributedNote = new ConsultNote(
            patientAuthorizationService.loadAuthorizedPatient(consultNote.getPatient().getId()),
            author, consultNote.getNoteText());
        return consultNoteRepository.save(attributedNote);
    }
}
