-- 19/12/2026 : le nom d'un document de l'agent devient « <type de document> - <nom de l'agent>.<extension> »
-- (pour « Autre document », la précision saisie remplace le type). Les documents déjà enregistrés sont renommés.
UPDATE drh_documents_employe d
SET nom_fichier = left(
      regexp_replace(
        CASE
          WHEN d.type_document = 'AUTRE' AND coalesce(trim(d.libelle), '') <> '' THEN upper(left(trim(d.libelle), 1)) || substr(trim(d.libelle), 2)
          WHEN d.type_document = 'CONTRAT' THEN 'Contrat de travail'
          WHEN d.type_document = 'CV' THEN 'Curriculum vitae'
          WHEN d.type_document = 'APTITUDE_PHYSIQUE' THEN 'Certificat d''aptitude physique'
          WHEN d.type_document = 'BONNE_VIE_MOEURS' THEN 'Certificat de bonne vie et mœurs'
          WHEN d.type_document = 'CARTE_IDENTITE' THEN 'Copie de la carte d''identité'
          WHEN d.type_document = 'CARTE_ONEM' THEN 'Carte ONEM'
          WHEN d.type_document = 'DIPLOME' THEN 'Diplôme'
          ELSE 'Autre document'
        END || ' - ' || e.nom_complet,
        '[\\/:*?"<>|]+', ' ', 'g'), 200)
    || CASE d.type_mime
         WHEN 'application/pdf' THEN '.pdf'
         WHEN 'image/png' THEN '.png'
         WHEN 'image/webp' THEN '.webp'
         ELSE '.jpg'
       END
FROM drh_employes e
WHERE e.id = d.employe_id;
