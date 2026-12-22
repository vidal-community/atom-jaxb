# atom-woodstox : lecture et écriture Atom sans JAXB

## Intention

Pendant l'optimisation de la lecture (`AtomJaxb.unmarshal`, extensions lues
en StAX), on a supposé qu'un lecteur/écrivain Atom écrit directement sur
Woodstox serait nettement plus rapide que JAXB. Ce projet vérifie cette
supposition avec un module publiable, sans réécrire `atom-jaxb`.

Le module est une alternative publiée dès son arrivée sur master, sans
attendre le verdict des benchmarks : un seul artefact sans JAXB,
utilisable en Java 8 comme en Java 11+, qui pourrait à terme rendre
inutile la branche de maintenance `java-8` (1.1.x, javax). Les benchmarks
disent ensuite de combien il est plus rapide.

## Objectifs

- Un module `atom-woodstox`, compilé en Java 8, qui lit et écrit les flux
  et entrées Atom comme `atom-jaxb` : même XML produit, mêmes éléments
  gardés ou ignorés en lecture.
- Un seul modèle pour les deux implémentations, `atom-model` : les mêmes
  classes, lues et écrites par l'une comme par l'autre. Un utilisateur
  passe de l'une à l'autre en changeant la dépendance et la classe
  d'entrée, et un test différentiel peut comparer leurs lectures avec
  `equals`.
- Un module de tests partagé que les deux implémentations passent.
- Des benchmarks JMH qui comparent les deux sur les mêmes flux, dans le
  même run.

## Non-objectifs

- Modifier le comportement ou l'API d'`atom-jaxb`. Ses beans changent de
  jar (`atom-model`, dépendance transitive), pas de package. Une seule
  différence : `Entry.builder().addAttribute` d'un attribut sans espace de
  noms ne lève plus de `NullPointerException`.
- Supporter les sous-classes d'`ExtensionElement` écrites par les
  utilisateurs (dans `atom-jaxb` elles passent par `toJAXBElement`, qui
  n'a pas d'équivalent sans JAXB).
- Rétroporter quoi que ce soit sur la branche `java-8`.

## Anti-objectifs

- Un module plus rapide qui écrit ou lit autre chose que JAXB : la
  comparaison de vitesse ne vaut que si la sortie est la même, au sens
  défini dans « Même sortie » plus bas.
- Un module qui ne tourne pas réellement en Java 8 (API Java 9+ ou
  dépendance compilée pour Java 9+).

## Contraintes

- Les beans d'`atom-jaxb` portent des annotations `jakarta.xml.bind`. La
  JVM ignore en silence une annotation dont la classe est absente au
  runtime : les beans annotés marchent sans JAXB, tant que rien ne charge
  `DateAdapter` ni `ExtensionElementAdapter`, qui étendent `XmlAdapter`.
- `jakarta.xml.bind-api` 4.x est compilé en Java 11 (class file 55),
  illisible pour `javac --release 8`. La 3.0.1 est compilée en Java 8
  (class file 52) et a le même package `jakarta.xml.bind.annotation` :
  `atom-model` compile contre elle en scope `provided`, `atom-jaxb` garde
  la 4.x au runtime.
- Java 8 : `<java.version>8</java.version>` dans le pom du module, le
  compilateur utilise déjà `<release>${java.version}</release>`, donc les
  API Java 9+ sont refusées à la compilation. La CI tourne en JDK 11.
- Woodstox 7.x demande Java 8 (dernière version 7.3.0). Seules
  dépendances : `woodstox-core` et `stax2-api`.
- Le comportement de lecture de référence est celui d'`atom-jaxb`, épinglé
  par ses tests (`StreamReadingTest.EDGE_CASES` en particulier) : éléments
  sans espace de noms ignorés, éléments Atom inconnus ignorés, extensions
  imbriquées vides supprimées, ordre des attributs gardé, attributs
  supplémentaires d'`entry` (`getAdditionalAttributes`) lus.
- Ordre d'écriture des éléments : celui des `propOrder` de `Feed` et
  `Entry`. Dates écrites en UTC au format `yyyy-MM-dd'T'HH:mm:ss'Z'`
  (`DateAdapter`), lues avec `OffsetDateTime.parse`.

## Approches envisagées

Pour le modèle :

- **Un module de modèle commun, `atom-model` (retenu).** Les beans
  annotés d'`atom-jaxb`, compilés en Java 8 contre l'API 3.0.1, servent
  aux deux implémentations : les annotations absentes au runtime sont
  ignorées. Compilés ainsi, ils passent les 26 fixtures partagées sur le
  runtime Glassfish actuel sans changement.
- **Une copie du modèle sans annotations**, la première version de ce
  design, qui croyait que JAXB imposait ses annotations sur les beans et
  donc un modèle par implémentation. Deux jeux de classes divergent, et
  un test différentiel ne peut pas comparer leurs lectures avec `equals`.
- **Des bindings XML externes** à la place des annotations : ils
  n'existent que dans MOXy. Il faudrait changer d'implémentation JAXB,
  alors que les fixtures fixent les comportements de Glassfish
  `jaxb-runtime`.
- **Un `AnnotationReader` maison** branché dans l'implémentation de
  Glassfish : API interne, fragile.

Pour Woodstox ou Jackson : Woodstox (API Stax2) directement.
`jackson-dataformat-xml` fait du databinding par-dessus Woodstox, il
ajoute une couche, et il gère mal les espaces de noms, alors que les
éléments d'extension d'Atom reposent dessus.

Pour les tests communs, deux façons :

- **A. Module de tests partagé (retenu).** Un module `atom-tests`, Java 8,
  jamais publié, contient les fixtures XML et des tests JUnit 4 abstraits
  qui s'appuient sur une seule opération : lire du XML puis le réécrire.
  Chaque module branche son implémentation. Un cas ajouté profite aux deux.
- **B. Fixtures partagées seulement**, chaque module avec son lanceur.
  Moins couplé, mais les lanceurs divergent et un cas peut ne tourner que
  d'un côté.

A est retenu par l'utilisateur : c'est la seule façon de garantir que les
deux implémentations produisent la même sortie.

## Ce qui a été décidé

### Modules

```
pom.xml            (parent, ajoute atom-tests, atom-model et atom-woodstox aux modules)
atom-model/        Java 8, publié : beans, builders, adapters, ObjectFactory, package-info
atom-jaxb/         dépend d'atom-model, garde AtomJaxb et ExtensionElementStreamReader,
                   + dépendance de test sur atom-tests
atom-tests/        Java 8, non publié (deploy et central-publishing sautés)
atom-woodstox/     Java 8, publié comme atom-jaxb, dépend d'atom-model
benchmark/         + dépendance sur atom-woodstox, + benchmarks Woodstox
```

### Même sortie

*Choix de Claude.* Les deux implémentations produisent du XML équivalent,
pas identique à l'octet près : noms qualifiés, préfixes, valeurs,
attributs et ordre des éléments comptent ; indentation, déclaration XML
(`standalone`), ordre des attributs et emplacement des déclarations
d'espaces de noms ne comptent pas. Reproduire le sérialiseur de JAXB à
l'octet près donnerait un écrivain bien plus gros, calqué sur ses
particularités. Les tests partagés comparent avec cette règle (XMLUnit
ou un équivalent, au choix du constructeur).

Depuis la PR #220, JAXB ne réécrit plus `null:xmlns` en relisant des
extensions : la sortie de référence des fixtures partagées est propre,
il n'y a pas de différence connue à porter. `<content/>`, écrit pour toute
entrée sans contenu (`Contents.EMPTY` par défaut), est du XML valide et
fait partie de la sortie de référence : `atom-woodstox` l'écrit aussi.
Le `null:k` d'un attribut dont l'espace de noms n'a pas de préfixe
(`ExtensionElementWritingTest.writes_attribute_namespace_without_prefix_outside_xmlns`)
est du XML valide lui aussi ; `atom-woodstox` écrit la même chose
(*choix de Claude*), à corriger des deux côtés ensemble plus tard.

### atom-woodstox

- Lit et écrit les beans d'`atom-model`. Son lecteur, son écrivain et sa
  classe d'entrée sont dans le package du modèle,
  `fr.vidal.oss.jaxb.atom.core`, dans le jar `atom-woodstox` (*choix de
  Claude*) : ils y appellent en package-private ce qu'un utilisateur ne
  doit pas appeler, les builders sans contrôle des champs obligatoires
  (`buildUnchecked()`, JAXB lisant sans les contrôler) et le formatage des
  dates hors de `DateAdapter` (`AtomDates`), dont le chargement chargerait
  `XmlAdapter`. Des points d'accès publics marqués internes auraient
  ajouté à l'API que voient les utilisateurs d'`atom-jaxb` des méthodes
  qu'un commentaire seul tiendrait à l'écart. Le prix du package splitté
  est le module path, où deux jars ne partagent pas un package : il est
  déjà payé par `atom-jaxb`, qui garde `AtomJaxb` dans ce package à côté
  d'`atom-model`, et le projet ne déclare pas de nom de module.
- Le constructeur d'`ExtensionElement` reste public, pour les sous-classes
  des utilisateurs d'`atom-jaxb` : l'écrivain d'`atom-woodstox` refuse
  toute autre sous-classe que `SimpleElement` et `StructuredElement`.
- Ses tests tournent sans aucune classe JAXB sur le classpath
  (`jakarta.xml.bind-api`, qu'apporte `xmlunit-core`, est exclu) : ils
  montrent que les beans annotés marchent sans JAXB.
- Une classe d'entrée qui reprend la forme d'`AtomJaxb.unmarshal` : lecture
  depuis un `XMLStreamReader` que l'appelant configure (DTD, entités
  externes), écriture d'un `Feed` ou d'une `Entry` dans un
  `XMLStreamWriter`. Le nom et les surcharges de commodité sont laissés au
  constructeur.

### atom-tests

- Fixtures XML tirées des tests de lecture actuels d'`atom-jaxb`
  (`UnmarshallingTest`, `StreamReadingTest`, `ExtensionElementReadingTest`,
  `DateUnmarshallingTest`, `DateEdgeCasesTest`) : pour chacune, le XML lu et
  le XML attendu après réécriture.
- Tests abstraits JUnit 4 + AssertJ (déjà utilisés) qui appellent
  l'opération « lire puis réécrire » fournie par chaque module.
- Les tests qui construisent un flux par les builders (`MarshallingTest`,
  tests d'écriture des extensions) restent propres à chaque module ;
  `atom-woodstox` en a son portage. Avec le modèle commun, ils pourraient
  passer dans `atom-tests` : laissé à une PR suivante.
- Les tests existants d'`atom-jaxb` restent en place.

### Benchmarks

Dans `benchmark/`, une méthode Woodstox à côté de chaque méthode JAXB, sur
les mêmes flux : celui de `Marshaller` (écriture) et celui de 250 entrées
d'`Unmarshaller` (lecture).

*Choix de Claude.* Avec `woodstox-core` dans le classpath du benchmark,
`XMLInputFactory.newInstance()` choisirait Woodstox pour la lecture StAX
de JAXB aussi, sans que ça se voie. Les mesures JAXB existantes fixent
donc explicitement le parseur du JDK, pour rester comparables à
l'historique, et une mesure JAXB sur Woodstox s'ajoute : elle sépare ce
que coûte JAXB de ce qu'apporte le parseur.

### Java 8 et CI

*Choix de Claude.* `--release 8` ne détecte pas une dépendance compilée
pour Java 9+ ni un comportement propre au runtime Java 8. Les tests
d'`atom-tests` et d'`atom-woodstox` tournent donc aussi sur un JDK 8 en
CI, en plus du build JDK 11. Points à régler par le constructeur :
l'enforcer du parent exige `[${java.version},)` (11 au niveau du parent),
et il faut vérifier que le wrapper Maven 3.10.3 tourne sur Java 8 (sinon,
compiler en JDK 11 et lancer seulement les tests sur un JDK 8, par
toolchain par exemple).

### Publication

`atom-woodstox` entre directement dans `<modules>` : publié en snapshot à
chaque push sur master et à chaque release, comme `atom-jaxb`.
`atom-model` aussi, puisque les deux en dépendent.
`atom-tests` saute le déploiement comme `benchmark/`.

## Laissé au constructeur

- Le nom de la classe d'entrée et ses surcharges.
- La forme exacte des fixtures (fichiers en ressources ou constantes Java)
  et de l'interface que chaque module implémente dans `atom-tests`.
- L'organisation interne du lecteur et de l'écrivain.
