# Tests différentiels atom-jaxb / atom-woodstox

## Intention

Les 26 fixtures partagées (`atom-tests`) ne couvrent que les cas auxquels
quelqu'un a pensé. Les deux écarts trouvés sur la PR #223 (texte autour
d'un enfant, `A<x/>`) venaient de cas que personne n'avait écrits. Un test
qui génère beaucoup de documents Atom et compare les deux implémentations
trouve ces cas tout seul.

Depuis la PR #223, les deux implémentations lisent vers les mêmes beans
(`atom-model`, package `fr.vidal.oss.jaxb.atom.core`) : les objets lus se
comparent champ par champ, de façon récursive (`equals` de `Feed` et
`Entry` ne compare que l'id).

## Objectifs

- Un module `atom-differential`, Java 11, non publié, lancé par
  `./mvnw verify` comme les autres modules.
- Un générateur de documents Atom XML aléatoires, reproductible par
  graine.
- Deux propriétés vérifiées sur chaque document généré :
  1. **Lecture** : `AtomJaxb.unmarshal` (parseur StAX du JDK, DTD
     désactivée, comme `StaxRoundtripTest`) et `AtomWoodstox.read` (Woodstox)
     rendent des objets profondément égaux, ou lèvent tous deux une exception.
  2. **Écriture** : l'objet lu par JAXB, écrit par le `Marshaller` JAXB
     (comme `JaxbRoundtripTest.write`) et par `AtomWoodstox.write`, donne
     deux documents que `AtomJaxb.unmarshal` relit en objets profondément
     égaux (comparaison récursive, jamais `equals` : celui de `Feed` et
     `Entry` ne compare que l'id), ou les deux lèvent une exception. Sont
     ignorés `Namespace.prefix`, l'ordre des listes d'attributs et les
     attributs de déclaration `xmlns`, rien d'autre. La propriété de lecture
     est stricte. Les fixtures d'`atom-tests` restent comparées
     strictement.
- En cas d'écart, le rapport donne la graine, le numéro d'essai, le plus
  petit document qui diverge encore (réduction automatique) et les deux
  résultats.
- Chaque écart trouvé est corrigé dans la PR : `atom-woodstox` s'aligne sur
  JAXB, et le cas devient une fixture d'`atom-tests` capturée depuis JAXB.
  La PR arrive avec un test vert.

## Non-objectifs

- Comparer avec l'`Unmarshaller` JAXB brut : la référence de lecture
  d'`atom-woodstox` est `AtomJaxb.unmarshal`, dont il est le portage.
- Générer du XML mal formé, tronqué ou avec DTD : déjà couvert par les
  tests existants, et les parseurs y diffèrent par construction.
- Les deux différences volontaires d'`atom-woodstox` : un préfixe lié à
  deux URI sur une même balise à l'écriture, et le writer
  « namespace-repairing ». Un écart d'écriture où Woodstox lève
  `XMLStreamException` pour un conflit de préfixe n'est pas un échec.
- Le bogue de jaxb-runtime suivi dans
  [#224](https://github.com/vidal-community/atom-jaxb/issues/224) : un
  préfixe redéclaré vers une autre URI alors que son ancienne URI est aussi
  liée à un second préfixe dans la portée. Le générateur ne produit pas
  cette forme.
- Le comportement d'`atom-model` suivi dans
  [#225](https://github.com/vidal-community/atom-jaxb/issues/225) : les
  éléments d'extension sont gardés dans un `Set`, donc des frères identiques
  à leur préfixe près survivent à la lecture, puis JAXB les écrit avec le
  même préfixe et la relecture les fusionne. Le générateur ne produit pas
  de tels frères.

## Anti-objectifs

- Un test qui échoue au hasard en CI : la graine est fixe par défaut.
- Un test qui rallonge le build de plus de ~30 s.
- Corriger `atom-jaxb` pour l'aligner sur Woodstox : JAXB reste la
  référence. Un écart où JAXB a clairement tort (exception interne, perte de
  données) est signalé dans le rapport final et la PR, pas corrigé ici.

## Approches

- **jqwik (écarté).** Génération et réduction intégrées, mais ses auteurs
  demandent depuis la 1.10 qu'aucun agent IA ne l'utilise (clause
  « Anti-AI Usage » de leur guide) ; ce module est écrit et lancé par des
  agents.
- **junit-quickcheck (écarté).** JUnit 4, mais peu maintenu, et sa
  réduction suppose des générateurs typés qu'il faudrait écrire de toute
  façon.
- **Générateur maison (retenu).** Un arbre de nœuds XML construit avec un
  `java.util.Random` graine, rendu en texte ; la réduction retire des nœuds
  de l'arbre tant que l'écart persiste. Aucune dépendance de plus,
  JUnit 4 comme le reste du projet.

## Décisions

- Graine par défaut fixe, nombre d'essais par défaut 1000 ; surchargeables
  par `-Ddifferential.seed=<long>` et `-Ddifferential.tries=<n>` pour
  explorer en local.
- Ce que le générateur couvre : racine `feed` ou `entry` ; enfants Atom
  connus dans un ordre quelconque, absents, répétés ; `author`/`contributor`
  avec ou sans `name`, `email`, `uri` ; `link` avec `rel` connus, inconnus
  ou absents, `href` absent ; `category` avec ou sans `term`, `scheme`,
  `label` ; `summary`/`content` avec `type` connus, inconnus ou absents ;
  texte mêlé d'éléments enfants ; dates valides (UTC, décalage, fractions
  de seconde) et illisibles ou vides ; éléments d'extension à espaces de
  noms et préfixes variés (y compris espace de noms par défaut et
  redéclarations), imbriqués jusqu'à 3 niveaux, vides ou blancs, avec
  attributs qualifiés ou non ; éléments Atom inconnus ; éléments sans
  espace de noms ; attributs supplémentaires sur `entry` ; texte avec
  entités, caractères hors BMP, CDATA, commentaires, instructions de
  traitement, blancs.
- Le module est exclu de la publication comme le benchmark :
  `maven-deploy-plugin` `skip` et `excludeArtifacts`.

## Laissé au constructeur

La forme de l'arbre de nœuds, les poids du générateur, l'algorithme exact
de réduction (gourmand, un nœud à la fois, suffit), la façon de comparer
quand l'égalité de collections dépend de leur type concret.
