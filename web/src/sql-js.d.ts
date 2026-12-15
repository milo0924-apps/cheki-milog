declare module 'sql.js' {
  export interface QueryExecResult {
    columns: string[];
    values: any[][];
  }
  export interface SqlJsDatabase {
    exec(sql: string): QueryExecResult[];
    close(): void;
  }
  export interface SqlJsStatic {
    Database: new (data?: ArrayLike<number> | Buffer | null) => SqlJsDatabase;
  }
  export default function initSqlJs(config?: {
    locateFile?: (file: string) => string;
  }): Promise<SqlJsStatic>;
}
