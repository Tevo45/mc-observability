(defproject net.riajuu/observability "1.0.0-SNAPSHOT"
  :url "https://sr.ht/~tevo/mc-observability"
  :repositories [["papermc" "https://repo.papermc.io/repository/maven-public/"]]
  :dependencies [[org.clojure/clojure "1.12.2"]
                 [org.clojure/data.json "2.5.1"]

                 [clojurewerkz/machine_head "1.0.0"]

                 [io.prometheus/simpleclient_hotspot "0.12.0"]
                 [clj-commons/iapetos "0.1.14"]]
  :java-source-paths ["src"]
  :profiles {:provided {:dependencies [[com.destroystokyo.paper/paper-api "1.12.2-R0.1-SNAPSHOT"]]}
             :uberjar {:aot :all}})
